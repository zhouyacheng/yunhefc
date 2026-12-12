package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.stats.application.PlayerStatsRow;
import com.yunhefc.stats.application.StatsQueryService;
import com.yunhefc.stats.application.StatsRollupApplicationService;
import com.yunhefc.stats.application.StatsSummaryWriter;
import com.yunhefc.stats.infrastructure.StatsRollupJob;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerContext;
import org.quartz.Trigger;
import org.quartz.TriggerKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

/**
 * 统计汇总：口径、幂等、失败保留上次结果、Redis 缓存与 STA-01 读取。
 */
class StatsRollupIT extends IntegrationTestSupport {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Autowired
    private StatsRollupApplicationService rollupService;

    @Autowired
    private StatsQueryService statsQueryService;

    @Autowired
    private ApplicationContext context;

    @MockitoSpyBean
    private RegistrationReadPort registrationReadPort;

    @MockitoSpyBean
    private StatsSummaryWriter summaryWriter;

    @Test
    void rollsUpCurrentSeasonConfirmedRegistrationsAndEventsAndIsIdempotent() throws Exception {
        String season = currentSeason();
        Long first = insertPlayer("13900006601", "汇总球员一");
        Long second = insertPlayer("13900006602", "汇总球员二");
        Long third = insertPlayer("13900006603", "汇总球员三");
        Long fourth = insertPlayer("13900006604", "汇总球员四");
        Long waitlisted = insertPlayer("13900006607", "汇总候补");
        Long cancelledRegistration = insertPlayer("13900006608", "汇总取消报名");
        Long removedRegistration = insertPlayer("13900006609", "汇总移除报名");

        LocalDateTime start = ShanghaiTime.now().minus(Duration.ofHours(3));
        Long counted = insertMatch("stats汇总本季", season, 4, start);
        Long cancelled = insertMatch("stats汇总取消", season, 6, start);
        Long previous = insertMatch("stats汇总上季", previousSeason(), 4, start);
        Long fallback = insertMatch("stats汇总空赛季", "", 4, start);

        registration(counted, first);
        registration(counted, second);
        registration(counted, third);
        registration(counted, waitlisted, 1);
        registration(counted, cancelledRegistration, 2);
        registration(counted, removedRegistration, 3);
        event(counted, 0, first, second);
        event(counted, 1, first, null);
        event(counted, 0, third, null);

        registration(cancelled, first);
        event(cancelled, 0, first, null);

        registration(previous, first);
        event(previous, 0, first, null);

        registration(fallback, first);
        event(fallback, 0, first, null);

        runJob();
        runJob();

        assertStats(first, season, 2, 2, 0);
        assertStats(second, season, 1, 0, 1);
        assertStats(third, season, 1, 1, 0);
        assertThat(statsRows(season, fourth)).isZero();
        // 候补、已取消、已移除报名不计入统计出场。
        assertThat(statsRows(season, waitlisted)).isZero();
        assertThat(statsRows(season, cancelledRegistration)).isZero();
        assertThat(statsRows(season, removedRegistration)).isZero();
        assertThat(statsRowCount(season)).isEqualTo(3);

        // 历史赛季同样汇总，取消比赛不计入任何赛季。
        assertStats(first, previousSeason(), 1, 1, 0);
        assertThat(statsRowCount(previousSeason())).isEqualTo(1);
        assertThat(redisTemplate.keys("yunhefc:stats:*")).hasSize(2);
    }

    @Test
    void rollsUpOwnGoalsAndInternalLeagueWinRate() throws Exception {
        String season = currentSeason();
        Long first = insertPlayer("13900006631", "队内统计甲");
        Long second = insertPlayer("13900006632", "队内统计乙");
        Long absent = insertPlayer("13900006633", "队内统计缺勤");
        LocalDateTime start = ShanghaiTime.now().minus(Duration.ofHours(3));

        Long win = insertMatch("stats队内胜", season, 1, 4, start, 2, 1);
        registration(win, first);
        registration(win, second);
        registration(win, absent);
        grouping(win, Map.of(first, 0, absent, 0));

        Long draw = insertMatch("stats队内平", season, 1, 4, start, 1, 1);
        registration(draw, first);
        grouping(draw, Map.of(first, 0));

        Long ungrouped = insertMatch("stats队内未分组", season, 1, 4, start, 3, 0);
        registration(ungrouped, first);

        Long unknownScore = insertMatch("stats队内无比分", season, 1, 4, start, null, null);
        registration(unknownScore, first);
        grouping(unknownScore, Map.of(first, 0));

        Long training = insertMatch("stats训练", season, 2, 4, start, 3, 0);
        registration(training, first);
        grouping(training, Map.of(first, 0));

        Long official = insertMatch("stats对外", season, 0, 4, start, 3, 0);
        registration(official, first);
        grouping(official, Map.of(first, 0));
        event(official, 1, first, null);

        runJob();
        runJob();

        assertStats(first, season, 6, 0, 0);
        assertInternalStats(first, season, 1, 2, 1);
        // 确认报名但不在分组内：计入分母，无归属不计胜场。
        assertStats(second, season, 1, 0, 0);
        assertInternalStats(second, season, 0, 1, 0);
        // 确认报名即计入出场与胜率，不再要求考勤到场。
        assertStats(absent, season, 1, 0, 0);
        assertInternalStats(absent, season, 0, 1, 1);

        // 改比分后重算覆盖胜场，证明三列按批取数据重算而非累加。
        jdbc.update("UPDATE team_match SET score_home = 2, score_away = 1 WHERE id = ?", draw);
        runJob();
        assertStats(first, season, 6, 0, 0);
        assertInternalStats(first, season, 1, 2, 2);
    }

    @Test
    void zerosResidualSummaryForSeasonWithoutMatches() throws Exception {
        String stale = "2001";
        Long player = insertPlayer("13900006605", "汇总残留球员");
        insertStats(player, stale, 9, 8, 7);

        runJob();

        assertStats(player, stale, 0, 0, 0);
    }

    @Test
    void isolatesSeasonWriteFailureAndKeepsOtherSeasonsFresh() throws Exception {
        String previous = previousSeason();
        Long player = insertPlayer("13900006606", "汇总隔离球员");
        insertStats(player, previous, 9, 8, 7);
        LocalDateTime start = ShanghaiTime.now().minus(Duration.ofHours(3));
        Long currentMatch = insertMatch("stats隔离本季", currentSeason(), 4, start);
        Long previousMatch = insertMatch("stats隔离上季", previous, 4, start);
        registration(currentMatch, player);
        registration(previousMatch, player);

        doThrow(new IllegalStateException("season write failed"))
                .when(summaryWriter).replace(argThat(rows -> rows.stream()
                        .anyMatch(row -> previous.equals(row.getSeason()))), any());

        runJob();

        assertStats(player, previous, 9, 8, 7);
        assertStats(player, currentSeason(), 1, 0, 0);
    }

    @Test
    void keepsPreviousSummaryWhenRollupFails() throws Exception {
        String season = currentSeason();
        Long player = insertPlayer("13900006611", "汇总失败保留");
        insertStats(player, season, 9, 8, 7);
        insertMatch("stats汇总失败", season, 4, ShanghaiTime.now().minus(Duration.ofHours(3)));

        doThrow(new IllegalStateException("registration read failed"))
                .when(registrationReadPort).findConfirmedPlayerIdsByMatchIds(any());

        runJob();

        assertStats(player, season, 9, 8, 7);
    }

    @Test
    void refreshesCacheAndTeamStatsAndGroupingReadShareTheSummary() throws Exception {
        String season = currentSeason();
        Long player = insertPlayer("13900006621", "汇总缓存球员");
        LocalDateTime start = ShanghaiTime.now().minus(Duration.ofHours(3));
        Long match = insertMatch("stats汇总缓存", season, 4, start);
        registration(match, player);
        event(match, 0, player, null);

        runJob();


        assertThat(redisTemplate.keys("yunhefc:stats:*")).isNotEmpty();
        mockMvc.perform(get("/api/v1/c/team/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.season").value(season))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].playerId").value(player))
                .andExpect(jsonPath("$.data.items[0].appearances").value(1))
                .andExpect(jsonPath("$.data.items[0].goals").value(1))
                .andExpect(jsonPath("$.data.items[0].assists").value(0))
                .andExpect(jsonPath("$.data.items[0].updatedAt").isNotEmpty());

        Map<Long, PlayerStatsRow> grouped = statsQueryService.seasonStats(1L, season);
        assertThat(grouped.get(player).appearances()).isEqualTo(1);
        assertThat(grouped.get(player).goals()).isEqualTo(1);

        // 汇总表被直接改写后，STA-01 仍命中缓存（允许最多 1 分钟延迟）。
        jdbc.update("""
                UPDATE player_stats_summary SET appearances = 0, goals = 0, assists = 0
                WHERE team_id = 1 AND player_id = ? AND season = ?
                """, player, season);
        mockMvc.perform(get("/api/v1/c/team/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].appearances").value(1));
    }

    @Test
    void quartzJobIsRegisteredEveryMinute() {
        JobDetail detail = context.getBean("statsRollupJobDetail", JobDetail.class);
        assertThat(detail.getJobClass()).isEqualTo(StatsRollupJob.class);
        assertThat(detail.getKey()).isEqualTo(JobKey.jobKey("statsRollupJob", "yunhefc"));

        Trigger trigger = context.getBean("statsRollupTrigger", Trigger.class);
        assertThat(trigger).isInstanceOf(CronTrigger.class);
        assertThat(((CronTrigger) trigger).getCronExpression()).isEqualTo("0 * * * * ?");
        assertThat(trigger.getKey())
                .isEqualTo(TriggerKey.triggerKey("statsRollupTrigger", "yunhefc"));
        assertThat(trigger.getJobKey()).isEqualTo(detail.getKey());
    }

    private void runJob() throws Exception {
        StatsRollupJob job = new StatsRollupJob();
        job.setRollupService(rollupService);
        JobExecutionContext context = mock(JobExecutionContext.class);
        Scheduler scheduler = mock(Scheduler.class);
        when(context.getScheduler()).thenReturn(scheduler);
        when(scheduler.getContext()).thenReturn(new SchedulerContext());
        when(context.getMergedJobDataMap()).thenReturn(new JobDataMap());
        job.execute(context);
    }

    private void assertStats(Long playerId, String season, int appearances, int goals, int assists) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT appearances, goals, assists FROM player_stats_summary
                WHERE team_id = 1 AND player_id = ? AND season = ?
                """, playerId, season);
        assertThat(((Number) row.get("appearances")).intValue()).isEqualTo(appearances);
        assertThat(((Number) row.get("goals")).intValue()).isEqualTo(goals);
        assertThat(((Number) row.get("assists")).intValue()).isEqualTo(assists);
    }

    private void assertInternalStats(Long playerId, String season, int ownGoals,
                                     int internalAppearances, int internalWins) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT own_goals, internal_appearances, internal_wins FROM player_stats_summary
                WHERE team_id = 1 AND player_id = ? AND season = ?
                """, playerId, season);
        assertThat(((Number) row.get("own_goals")).intValue()).isEqualTo(ownGoals);
        assertThat(((Number) row.get("internal_appearances")).intValue())
                .isEqualTo(internalAppearances);
        assertThat(((Number) row.get("internal_wins")).intValue()).isEqualTo(internalWins);
    }

    private int statsRows(String season, Long playerId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM player_stats_summary
                WHERE team_id = 1 AND player_id = ? AND season = ?
                """, Integer.class, playerId, season);
    }

    private int statsRowCount(String season) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM player_stats_summary WHERE team_id = 1 AND season = ?
                """, Integer.class, season);
    }

    private void insertStats(Long playerId, String season, int appearances, int goals, int assists) {
        jdbc.update("""
                INSERT INTO player_stats_summary (team_id, player_id, season, appearances, goals, assists)
                VALUES (1, ?, ?, ?, ?, ?)
                """, playerId, season, appearances, goals, assists);
    }

    private static String currentSeason() {
        return String.valueOf(LocalDate.now(SHANGHAI).getYear());
    }

    private static String previousSeason() {
        return String.valueOf(LocalDate.now(SHANGHAI).getYear() - 1);
    }

    private Long insertPlayer(String phone, String name) {
        Long role = jdbc.queryForObject(
                "SELECT id FROM app_role WHERE team_id = 1 AND code = 'PLAYER'", Long.class);
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 1)", phone);
        Long userId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, role);
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, type, position, skill)
                VALUES (1, ?, ?, 1, 2, 3)
                """, userId, name);
        return jdbc.queryForObject(
                "SELECT id FROM player WHERE user_id = ?", Long.class, userId);
    }

    private Long insertMatch(String title, String season, int status, LocalDateTime startAt) {
        return insertMatch(title, season, 1, status, startAt, null, null);
    }

    private Long insertMatch(String title, String season, int type, int status,
                             LocalDateTime startAt, Integer scoreHome, Integer scoreAway) {
        LocalDateTime endAt = startAt.plus(Duration.ofHours(2));
        LocalDateTime signupDeadline = startAt.toLocalDate()
                .atStartOfDay();
        LocalDateTime cancelLock = signupDeadline.plus(Duration.ofHours(1));
        long seasonNo = jdbc.queryForObject("""
                SELECT COALESCE(MAX(season_match_no), 0) + 1
                FROM team_match WHERE team_id = 1 AND season = ?
                """, Long.class, season);
        long totalNo = jdbc.queryForObject("""
                SELECT COALESCE(MAX(total_match_no), 0) + 1 FROM team_match WHERE team_id = 1
                """, Long.class);
        jdbc.update("""
                INSERT INTO team_match (team_id, title, type, start_at, end_at, signup_deadline,
                    cancel_lock, venue, season, home_team_name, away_team_name, status,
                    score_home, score_away, manual_status, capacity, season_match_no,
                    total_match_no, created_by)
                VALUES (1, ?, ?, ?, ?, ?, ?, '测试场地', ?, '橙队', '兰队', ?, ?, ?, 1, 30, ?, ?, 1)
                """, title, type, startAt, endAt,
                signupDeadline, cancelLock, season, status, scoreHome, scoreAway,
                seasonNo, totalNo);
        return jdbc.queryForObject("SELECT id FROM team_match WHERE title = ?", Long.class, title);
    }

    private void grouping(Long matchId, Map<Long, Integer> playerTeams) {
        jdbc.update("""
                INSERT INTO match_grouping (match_id, manual_weight, auto_weight,
                    roster_fingerprint, generated_at, saved_at, created_by)
                VALUES (?, 100.00, 0.00, ?, NOW(3), NOW(3), 1)
                """, matchId, "f".repeat(64));
        Long groupingId = jdbc.queryForObject(
                "SELECT id FROM match_grouping WHERE match_id = ?", Long.class, matchId);
        playerTeams.forEach((playerId, team) -> jdbc.update("""
                INSERT INTO match_grouping_player (grouping_id, player_id, team)
                VALUES (?, ?, ?)
                """, groupingId, playerId, team));
    }

    private void registration(Long matchId, Long playerId) {
        registration(matchId, playerId, 0);
    }

    private void registration(Long matchId, Long playerId, int status) {
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, 1, ?, NOW(3))
                """, matchId, playerId, status);
    }

    private void event(Long matchId, int type, Long playerId, Long assistPlayerId) {
        jdbc.update("""
                INSERT INTO match_event (match_id, team, type, player_id, assist_player_id,
                    minute, half, penalty, created_by)
                VALUES (?, 0, ?, ?, ?, 10, 0, 0, 1)
                """, matchId, type, playerId, assistPlayerId);
    }
}
