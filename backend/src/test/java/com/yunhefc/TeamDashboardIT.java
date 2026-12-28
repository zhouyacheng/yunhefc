package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yunhefc.common.time.ShanghaiTime;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.TimeUnit;

/**
 * M21 球队看板 DBD-01：权限矩阵、12 个月零填充与各类统计口径（P-210）。
 */
class TeamDashboardIT extends AccountITSupport {

    private static final String PATH = "/api/v1/c/team/dashboard";
    private static final String PASSWORD = "Passw0rd!";
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

    @Test
    void requiresDashboardPermission() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        insertUser("13900000801", "GUEST");
        Cookie guest = cLogin("13900000801", PASSWORD);
        mockMvc.perform(get(PATH).cookie(guest))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        jdbc.update("INSERT INTO app_user (phone, status) VALUES ('13900000802', 0)");
        Long pendingId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = '13900000802'", Long.class);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                pendingId, roleId("GUEST"));
        Cookie pending = cLogin("13900000802", PASSWORD);
        mockMvc.perform(get(PATH).cookie(pending))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40303));

        createPlayerUser("13900000803", "P210球员", 1, 1);
        Cookie player = cLogin("13900000803", PASSWORD);
        mockMvc.perform(get(PATH).cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        insertUser("13900000804", "ADMIN");
        Cookie admin = cLogin("13900000804", PASSWORD);
        mockMvc.perform(get(PATH).cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.window.toMonth")
                        .value(YearMonth.now(ShanghaiTime.ZONE).format(MONTH)))
                .andExpect(jsonPath("$.data.charts.members").value(true))
                .andExpect(jsonPath("$.data.charts.positions").value(true))
                .andExpect(jsonPath("$.data.charts.goals").value(true))
                .andExpect(jsonPath("$.data.charts.monthlyGoals").value(true))
                .andExpect(jsonPath("$.data.charts.registrations").value(true))
                .andExpect(jsonPath("$.data.charts.regions").value(true))
                .andExpect(jsonPath("$.data.charts.ledger").value(true));
    }

    @Test
    void chartVisibilityFollowsAdminConfiguration() throws Exception {
        createPlayerUser("13900000851", "P211球员", 10, 1);
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'dashboard.chartVisibility',
                    JSON_OBJECT('positions', FALSE, 'goals', TRUE, 'monthlyGoals', FALSE,
                        'registrations', FALSE, 'regions', TRUE, 'ledger', FALSE), 'JSON')
                """);

        Cookie player = cLogin("13900000851", PASSWORD);
        mockMvc.perform(get(PATH).cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.charts.members").value(true))
                .andExpect(jsonPath("$.data.charts.positions").value(false))
                .andExpect(jsonPath("$.data.charts.goals").value(true))
                .andExpect(jsonPath("$.data.charts.monthlyGoals").value(false))
                .andExpect(jsonPath("$.data.charts.registrations").value(false))
                .andExpect(jsonPath("$.data.charts.regions").value(true))
                .andExpect(jsonPath("$.data.charts.ledger").value(false))
                .andExpect(jsonPath("$.data.positions.length()").value(4));
    }

    @Test
    void invalidStoredChartConfigFallsBackPerField() throws Exception {
        createPlayerUser("13900000852", "P211非法配置", 11, 1);
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'dashboard.chartVisibility',
                    JSON_OBJECT('positions', 'x', 'goals', FALSE, 'ledger', TRUE, 'members', 'bad'), 'JSON')
                """);

        Cookie player = cLogin("13900000852", PASSWORD);
        mockMvc.perform(get(PATH).cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.charts.members").value(true))
                .andExpect(jsonPath("$.data.charts.positions").value(true))
                .andExpect(jsonPath("$.data.charts.goals").value(false))
                .andExpect(jsonPath("$.data.charts.monthlyGoals").value(true))
                .andExpect(jsonPath("$.data.charts.registrations").value(true))
                .andExpect(jsonPath("$.data.charts.regions").value(true))
                .andExpect(jsonPath("$.data.charts.ledger").value(true));

        jdbc.update("""
                UPDATE system_setting SET setting_value = JSON_QUOTE('bad')
                WHERE team_id = 1 AND setting_key = 'dashboard.chartVisibility'
                """);
        mockMvc.perform(get(PATH).cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.charts.members").value(true))
                .andExpect(jsonPath("$.data.charts.positions").value(true))
                .andExpect(jsonPath("$.data.charts.goals").value(true))
                .andExpect(jsonPath("$.data.charts.monthlyGoals").value(true))
                .andExpect(jsonPath("$.data.charts.registrations").value(true))
                .andExpect(jsonPath("$.data.charts.regions").value(true))
                .andExpect(jsonPath("$.data.charts.ledger").value(true));
    }

    @Test
    void positionRegionAndMemberSnapshotsUseActiveRoster() throws Exception {
        formalPlayer("13900000811", "P210门将", 1, 0, "上海");
        formalPlayer("13900000812", "P210后卫", 2, 1, "上海");
        formalPlayer("13900000813", "P210中场", 3, 2, null);
        Long guestUser = insertUser("13900000814", "GUEST");
        insertPlayer(guestUser, "P210外挂", 30, 0);
        jdbc.update("INSERT INTO app_user (phone, status) VALUES ('13900000816', 2)");
        Long disabledGuestUser = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = '13900000816'", Long.class);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                disabledGuestUser, roleId("GUEST"));
        insertPlayer(disabledGuestUser, "P210禁用外挂", 32, 0);
        Long deletedFormalUser = insertUser("13900000817", "PLAYER");
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, jersey, type, position, region, skill,
                    is_deleted)
                VALUES (1, ?, 'P210已删正式', 4, 1, 1, NULL, 3, 1)
                """, deletedFormalUser);
        Long deletedGuestUser = insertUser("13900000818", "GUEST");
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, jersey, type, position, region, skill,
                    is_deleted)
                VALUES (1, ?, 'P210已删外挂', 33, 0, 1, NULL, 3, 1)
                """, deletedGuestUser);

        jdbc.update("INSERT INTO app_user (phone, status) VALUES ('13900000815', 0)");
        Long pendingId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = '13900000815'", Long.class);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                pendingId, roleId("GUEST"));
        Long pendingPlayer = insertPlayer(pendingId, "P210待审", 31, 1);
        jdbc.update("UPDATE player SET position = 3 WHERE id = ?", pendingPlayer);

        Cookie player = cLogin("13900000811", PASSWORD);
        mockMvc.perform(get(PATH).cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.members.formalCount").value(3))
                .andExpect(jsonPath("$.data.members.guestCount").value(1))
                .andExpect(jsonPath("$.data.positions.length()").value(4))
                .andExpect(jsonPath("$.data.positions[0].position").value(0))
                .andExpect(jsonPath("$.data.positions[0].count").value(1))
                .andExpect(jsonPath("$.data.positions[1].count").value(1))
                .andExpect(jsonPath("$.data.positions[2].count").value(1))
                .andExpect(jsonPath("$.data.positions[3].count").value(0))
                .andExpect(jsonPath("$.data.regions[0].regionLabel").value("上海"))
                .andExpect(jsonPath("$.data.regions[0].count").value(2))
                .andExpect(jsonPath("$.data.regions[1].region").doesNotExist())
                .andExpect(jsonPath("$.data.regions[1].regionLabel").value("未填写"))
                .andExpect(jsonPath("$.data.regions[1].count").value(1));
    }

    @Test
    void seasonGoalsAssistsReadSummaryTableAndExcludeFutureSeasons() throws Exception {
        createPlayerUser("13900000821", "P210射手", 7, 1);
        Long playerId = playerId("13900000821");

        int currentYear = YearMonth.now(ShanghaiTime.ZONE).getYear();
        String previous = String.valueOf(currentYear - 1);
        String current = String.valueOf(currentYear);
        String future = String.valueOf(currentYear + 1);
        String departed = String.valueOf(currentYear - 2);
        summary(playerId, previous, 12, 7);
        summary(playerId, current, 3, 4);
        summary(playerId, future, 9, 9);
        // 汇总表残留的已离队球员不计入球队总量，也不单独展示该赛季。
        summary(999999L, previous, 50, 50);
        summary(999999L, departed, 60, 60);

        Cookie playerCookie = cLogin("13900000821", PASSWORD);
        mockMvc.perform(get(PATH).cookie(playerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.seasonGoalsAssists.length()").value(2))
                .andExpect(jsonPath("$.data.seasonGoalsAssists[0].season").value(previous))
                .andExpect(jsonPath("$.data.seasonGoalsAssists[0].goals").value(12))
                .andExpect(jsonPath("$.data.seasonGoalsAssists[0].assists").value(7))
                .andExpect(jsonPath("$.data.seasonGoalsAssists[1].season").value(current))
                .andExpect(jsonPath("$.data.seasonGoalsAssists[1].goals").value(3))
                .andExpect(jsonPath("$.data.seasonGoalsAssists[1].assists").value(4));
    }

    @Test
    void monthlyGoalsAssistsAttributeMatchMonthAndExcludeGuestsAndOutOfWindow() throws Exception {
        createPlayerUser("13900000871", "P223射手", 17, 1);
        Long shooterId = playerId("13900000871");
        Long guestUser = insertUser("13900000872", "GUEST");
        Long guestId = insertPlayer(guestUser, "P223外挂", 32, 0);

        YearMonth current = YearMonth.now(ShanghaiTime.ZONE);
        insertMatch(9401L, current.minusMonths(1).atDay(10).atTime(16, 0), 4);
        insertMatch(9402L, current.atDay(10).atTime(16, 0), 4);
        insertMatch(9403L, current.minusMonths(13).atDay(10).atTime(16, 0), 4);
        event(9401L, 0, shooterId, null);
        event(9402L, 0, shooterId, shooterId);
        event(9402L, 1, shooterId, null);
        event(9402L, 0, guestId, shooterId);
        event(9403L, 0, shooterId, null);

        Cookie playerCookie = cLogin("13900000871", PASSWORD);
        mockMvc.perform(get(PATH).cookie(playerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.monthlyGoalsAssists.length()").value(12))
                .andExpect(jsonPath("$.data.monthlyGoalsAssists[10].month")
                        .value(current.minusMonths(1).format(MONTH)))
                .andExpect(jsonPath("$.data.monthlyGoalsAssists[10].goals").value(1))
                .andExpect(jsonPath("$.data.monthlyGoalsAssists[10].assists").value(0))
                .andExpect(jsonPath("$.data.monthlyGoalsAssists[11].month")
                        .value(current.format(MONTH)))
                // 外挂进球不计，但本队在册球员的两次助攻均计（含外挂进球的助攻人）。
                .andExpect(jsonPath("$.data.monthlyGoalsAssists[11].goals").value(1))
                .andExpect(jsonPath("$.data.monthlyGoalsAssists[11].assists").value(2))
                .andExpect(jsonPath("$.data.monthlyGoalsAssists[0].goals").value(0));
    }

    @Test
    void dashboardResponseIsCachedForTenMinutesWhileChartsStayRealtime() throws Exception {
        createPlayerUser("13900000861", "P222缓存", 16, 1);
        Long playerId = playerId("13900000861");
        String current = String.valueOf(YearMonth.now(ShanghaiTime.ZONE).getYear());
        summary(playerId, current, 1, 2);

        Cookie playerCookie = cLogin("13900000861", PASSWORD);
        mockMvc.perform(get(PATH).cookie(playerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.seasonGoalsAssists[0].goals").value(1));

        String key = "yunhefc:dashboard:1";
        assertThat(redisTemplate.hasKey(key)).isTrue();
        assertThat(redisTemplate.getExpire(key, TimeUnit.SECONDS)).isBetween(540L, 600L);

        // 显隐不进入缓存：修改配置后下一次请求立即生效。
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'dashboard.chartVisibility', JSON_OBJECT('goals', FALSE), 'JSON')
                ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value)
                """);
        mockMvc.perform(get(PATH).cookie(playerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.charts.goals").value(false));

        jdbc.update("""
                UPDATE system_setting SET setting_value = JSON_OBJECT('members', FALSE)
                WHERE team_id = 1 AND setting_key = 'dashboard.chartVisibility'
                """);
        mockMvc.perform(get(PATH).cookie(playerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.charts.members").value(false))
                .andExpect(jsonPath("$.data.members.formalCount").value(1));
    }

    @Test
    void matchRegistrationsTakeLatestTwelveFinishedMatches() throws Exception {
        Long formal = createPlayerUser("13900000831", "P210正式", 8, 1);
        Long formalId = playerId("13900000831");
        Long guestUser = insertUser("13900000832", "GUEST");
        Long guestId = insertPlayer(guestUser, "P210报名外挂", 31, 0);

        for (int index = 1; index <= 13; index++) {
            insertMatch(9300L + index,
                    ShanghaiTime.now().minusDays(index).withHour(16).withMinute(0)
                            .withSecond(0).withNano(0), 4);
        }
        insertMatch(9399L, ShanghaiTime.now().plusDays(1).withHour(16).withMinute(0)
                .withSecond(0).withNano(0), 0);
        createPlayerUser("13900000833", "P210候补", 9, 1);
        register(9301L, formalId, 0);
        register(9301L, guestId, 0);
        register(9301L, playerId("13900000833"), 1);

        Cookie playerCookie = cLogin("13900000831", PASSWORD);
        mockMvc.perform(get(PATH).cookie(playerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.matchRegistrations.length()").value(12))
                .andExpect(jsonPath("$.data.matchRegistrations[11].matchId").value(9301))
                .andExpect(jsonPath("$.data.matchRegistrations[11].formalCount").value(1))
                .andExpect(jsonPath("$.data.matchRegistrations[11].guestCount").value(1))
                .andExpect(jsonPath("$.data.matchRegistrations[11].seasonMatchNo").value(301))
                .andExpect(jsonPath("$.data.matchRegistrations[0].matchId").value(9312))
                .andExpect(jsonPath("$.data.matchRegistrations[0].formalCount").value(0));
    }

    @Test
    void monthlyLedgerZeroFillsAndExcludesDeletedAndOutOfWindow() throws Exception {
        createPlayerUser("13900000841", "P210账本", 9, 1);
        Long categoryId = jdbc.queryForObject(
                "SELECT id FROM ledger_category ORDER BY id LIMIT 1", Long.class);
        YearMonth current = YearMonth.now(ShanghaiTime.ZONE);

        ledger(current.atDay(3).atTime(10, 0), 0, "1200.00", categoryId);
        ledger(current.atDay(4).atTime(10, 0), 1, "800.50", categoryId);
        ledger(current.minusMonths(1).atDay(3).atTime(10, 0), 0, "100.00", categoryId);
        ledger(current.minusMonths(13).atDay(3).atTime(10, 0), 0, "999.00", categoryId);
        jdbc.update("""
                INSERT INTO team_ledger_entry (team_id, type, category_id, amount, description,
                    occurred_at, created_by, is_deleted)
                VALUES (1, 0, ?, 50.00, '已删除', ?, 1, 1)
                """, categoryId, current.atDay(5).atTime(10, 0));

        Cookie playerCookie = cLogin("13900000841", PASSWORD);
        mockMvc.perform(get(PATH).cookie(playerCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ledgerMonthly.length()").value(12))
                .andExpect(jsonPath("$.data.ledgerMonthly[0].income").value(0.00))
                .andExpect(jsonPath("$.data.ledgerMonthly[10].income").value(100.00))
                .andExpect(jsonPath("$.data.ledgerMonthly[11].month").value(current.format(MONTH)))
                .andExpect(jsonPath("$.data.ledgerMonthly[11].income").value(1200.00))
                .andExpect(jsonPath("$.data.ledgerMonthly[11].expense").value(800.50));
    }

    private void formalPlayer(String phone, String name, int jersey, int position, String region) {
        Long userId = insertUser(phone, "PLAYER");
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, jersey, type, position, region, skill)
                VALUES (1, ?, ?, ?, 1, ?, ?, 3)
                """, userId, name, jersey, position, region);
    }

    private void insertMatch(long id, java.time.LocalDateTime startAt, int status) {
        String start = startAt.toString();
        jdbc.update("""
                INSERT INTO team_match (id, team_id, title, type, format, start_at, end_at,
                    signup_deadline, cancel_lock, venue, season, home_team_name, away_team_name,
                    status, capacity, season_match_no, total_match_no, created_by)
                VALUES (?, 1, 'P210看板比赛', 1, '8人制', ?, DATE_ADD(?, INTERVAL 2 HOUR),
                    DATE_SUB(?, INTERVAL 1 DAY), DATE_SUB(?, INTERVAL 2 HOUR), '测试场地', ?,
                    '橙队', '兰队', ?, 30, ?, ?, 1)
                """, id, start, start, start, start, String.valueOf(startAt.getYear()), status,
                (int) (id - 9000), (int) (id - 9000));
    }

    private void register(long matchId, long playerId, int status) {
        int type = jdbc.queryForObject(
                "SELECT type FROM player WHERE id = ?", Integer.class, playerId);
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, ?, ?, NOW())
                """, matchId, playerId, type, status);
    }

    private void event(long matchId, int type, Long playerId, Long assistPlayerId) {
        jdbc.update("""
                INSERT INTO match_event (match_id, team, type, player_id, assist_player_id,
                    minute, half, penalty, created_by)
                VALUES (?, 0, ?, ?, ?, 10, 1, 0, 1)
                """, matchId, type, playerId, assistPlayerId);
    }

    private void summary(long playerId, String season, int goals, int assists) {
        jdbc.update("""
                INSERT INTO player_stats_summary (team_id, player_id, season, appearances, goals,
                    assists, internal_appearances, internal_wins, own_goals)
                VALUES (1, ?, ?, 1, ?, ?, 0, 0, 0)
                """, playerId, season, goals, assists);
    }

    private void ledger(java.time.LocalDateTime occurredAt, int type, String amount,
                        Long categoryId) {
        jdbc.update("""
                INSERT INTO team_ledger_entry (team_id, type, category_id, amount, description,
                    occurred_at, created_by)
                VALUES (1, ?, ?, ?, 'P210账本', ?, 1)
                """, type, categoryId, amount, occurredAt);
    }
}
