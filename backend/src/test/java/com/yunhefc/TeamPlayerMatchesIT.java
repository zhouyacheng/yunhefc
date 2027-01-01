package com.yunhefc;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;

class TeamPlayerMatchesIT extends AccountITSupport {

    private static final long MATCH_A = 9001L;
    private static final long MATCH_B = 9002L;
    private static final long MATCH_IN_PROGRESS = 9003L;
    private static final long MATCH_CANCELLED = 9004L;
    private static final long MATCH_PREVIOUS_SEASON = 9005L;
    private static final long MATCH_WAITLISTED = 9006L;
    private static final long MATCH_CANCELLED_REGISTRATION = 9007L;
    private static final long MATCH_OTHER_TEAM = 9008L;
    private static final long MATCH_ASSIST = 9009L;
    private static final long MATCH_GOAL = 9010L;
    private static final long MATCH_REMOVED = 9012L;
    private static final long MATCH_POSTPONED = 9013L;

    @Test
    void returnsFinishedConfirmedSeasonMatchesSortedWithGoalsAssistsAndEffectiveScore() throws Exception {
        Long player = targetPlayer("13900000701", "P202球员", 7);
        Long assister = targetPlayer("13900000702", "P202助攻", 8);

        insertMatch(MATCH_A, 1L, "2026", 4, pastAt(120, 10), 9, 9);
        register(MATCH_A, player, 0);
        register(MATCH_A, assister, 0);
        event(8001L, MATCH_A, 0, 0, player, assister);
        event(8002L, MATCH_A, 0, 0, assister, null);
        event(8003L, MATCH_A, 0, 1, player, null);

        insertMatch(MATCH_B, 1L, "2026", 4, pastAt(90, 10), 3, 2);
        register(MATCH_B, player, 0);

        insertMatch(MATCH_IN_PROGRESS, 1L, "2026", 3, pastAt(60, 10), 1, 0);
        register(MATCH_IN_PROGRESS, player, 0);

        insertMatch(MATCH_CANCELLED, 1L, "2026", 6, pastAt(59, 10), null, null);
        register(MATCH_CANCELLED, player, 0);

        insertMatch(MATCH_PREVIOUS_SEASON, 1L, "2025", 4, pastAt(800, 10), 2, 0);
        register(MATCH_PREVIOUS_SEASON, player, 0);

        insertMatch(MATCH_WAITLISTED, 1L, "2026", 4, pastAt(30, 10), 1, 1);
        register(MATCH_WAITLISTED, player, 1);

        insertMatch(MATCH_CANCELLED_REGISTRATION, 1L, "2026", 4, pastAt(20, 10), 1, 1);
        register(MATCH_CANCELLED_REGISTRATION, player, 2);

        insertMatch(MATCH_OTHER_TEAM, 2L, "2026", 4, pastAt(10, 10), 1, 0);
        register(MATCH_OTHER_TEAM, player, 0);

        insertMatch(MATCH_REMOVED, 1L, "2026", 4, pastAt(40, 10), 1, 0);
        register(MATCH_REMOVED, player, 3);
        insertMatch(MATCH_POSTPONED, 1L, "2026", 5, pastAt(50, 10), 1, 0);
        register(MATCH_POSTPONED, player, 0);

        insertMatch(MATCH_ASSIST, 1L, "2026", 4, pastAt(150, 10), 9, 9);
        register(MATCH_ASSIST, player, 0);
        event(8004L, MATCH_ASSIST, 0, 0, assister, player);
        event(8005L, MATCH_ASSIST, 0, 0, player, null);
        jdbc.update("UPDATE match_event SET is_deleted = 1, deleted_at = NOW() WHERE id = ?", 8005L);

        insertMatch(MATCH_GOAL, 1L, "2026", 4, pastAt(180, 10), 0, 0);
        register(MATCH_GOAL, player, 0);
        event(8006L, MATCH_GOAL, 0, 0, player, assister);

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player).param("season", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.player.id").value(player))
                .andExpect(jsonPath("$.data.player.name").value("P202球员"))
                .andExpect(jsonPath("$.data.player.jersey").value(7))
                .andExpect(jsonPath("$.data.player.position").value(1))
                .andExpect(jsonPath("$.data.season").value("2026"))
                .andExpect(jsonPath("$.data.items.length()").value(4))
                .andExpect(jsonPath("$.data.items[0].matchId").value(MATCH_B))
                .andExpect(jsonPath("$.data.items[0].seasonMatchNo").value(2))
                .andExpect(jsonPath("$.data.items[0].totalMatchNo").value(2))
                .andExpect(jsonPath("$.data.items[0].scoreHome").value(3))
                .andExpect(jsonPath("$.data.items[0].scoreAway").value(2))
                .andExpect(jsonPath("$.data.items[0].goals").value(0))
                .andExpect(jsonPath("$.data.items[0].assists").value(0))
                .andExpect(jsonPath("$.data.items[1].matchId").value(MATCH_A))
                .andExpect(jsonPath("$.data.items[1].scoreHome").value(2))
                .andExpect(jsonPath("$.data.items[1].scoreAway").value(1))
                .andExpect(jsonPath("$.data.items[1].goals").value(1))
                .andExpect(jsonPath("$.data.items[1].assists").value(0))
                .andExpect(jsonPath("$.data.items[2].matchId").value(MATCH_ASSIST))
                .andExpect(jsonPath("$.data.items[2].scoreHome").value(1))
                .andExpect(jsonPath("$.data.items[2].scoreAway").value(0))
                .andExpect(jsonPath("$.data.items[2].goals").value(0))
                .andExpect(jsonPath("$.data.items[2].assists").value(1))
                .andExpect(jsonPath("$.data.items[3].matchId").value(MATCH_GOAL))
                .andExpect(jsonPath("$.data.items[3].goals").value(1))
                .andExpect(jsonPath("$.data.items[3].assists").value(0));
    }

    @Test
    void usesEffectiveSeasonWhenMatchSeasonIsBlank() throws Exception {
        Long player = targetPlayer("13900000741", "P202有效赛季", 13);
        String twoYearsAgo = twoYearsAgo();
        String effectiveSeason = twoYearsAgo.substring(0, 4);
        insertMatch(9011L, 1L, "", 4, twoYearsAgo, 1, 0);
        register(9011L, player, 0);

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player)
                        .param("season", effectiveSeason))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].season").value(effectiveSeason))
                .andExpect(jsonPath("$.data.items[0].seasonMatchNo").value(11));
    }

    @Test
    void sortsByStartAtDescThenIdDescForSameStart() throws Exception {
        Long player = targetPlayer("13900000751", "P202排序", 15);
        String sameStart = pastAt(70, 10);
        insertMatch(9014L, 1L, "2026", 4, sameStart, 1, 0);
        register(9014L, player, 0);
        insertMatch(9015L, 1L, "2026", 4, sameStart, 2, 0);
        register(9015L, player, 0);

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player).param("season", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].matchId").value(9015))
                .andExpect(jsonPath("$.data.items[1].matchId").value(9014));
    }

    @Test
    void emptySeasonAndUnknownOrNonPublicPlayers() throws Exception {
        Long player = targetPlayer("13900000711", "P202空赛季", 9);

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player).param("season", "2024"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.season").value("2024"))
                .andExpect(jsonPath("$.data.items.length()").value(0));

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player).param("season", "26"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player).param("season", "abcd"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", 999999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        Long guest = insertPlayer(insertUser("13900000712", "GUEST"), "P202外挂", 30, 0);
        Long pendingUser = pendingUser("13900000713");
        Long pendingPlayer = insertPlayer(pendingUser, "P202待审", 31, 1);
        Long disabledUser = disabledUser("13900000714");
        Long disabledPlayer = insertPlayer(disabledUser, "P202注销", 32, 1);
        Long otherTeamPlayer = otherTeamPlayer("13900000715", "P202他队");

        for (Long id : new Long[]{guest, pendingPlayer, disabledPlayer, otherTeamPlayer}) {
            mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", id))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(40401));
        }
    }

    @Test
    void anonymousAndPendingCanReadPublicPage() throws Exception {
        Long player = targetPlayer("13900000721", "P202公开", 11);
        String currentSeason = String.valueOf(com.yunhefc.common.time.ShanghaiTime.now().getYear());
        insertMatch(MATCH_GOAL, 1L, currentSeason, 4, currentSeason + "-03-01 10:00:00", 1, 0);
        register(MATCH_GOAL, player, 0);

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(1));

        pendingUser("13900000722");
        Cookie pending = cLogin("13900000722", "Passw0rd!");
        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player).cookie(pending))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(1));
    }

    @Test
    void signsAvatarUrlAndKeepsUnknownScoreAsNull() throws Exception {
        Long player = targetPlayer("13900000731", "P202头像", 12);
        String avatarKey = "avatar/" + player + "/p202.png";
        jdbc.update("UPDATE player SET avatar_url = ? WHERE id = ?", avatarKey, player);
        insertMatch(MATCH_GOAL, 1L, "2026", 4, "2026-03-01 10:00:00", null, null);
        register(MATCH_GOAL, player, 0);

        mockMvc.perform(get("/api/v1/c/team/players/{id}/matches", player).param("season", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.player.avatarUrl").value(avatarMockUrl(avatarKey)))
                .andExpect(jsonPath("$.data.items[0].scoreHome").value(nullValue()))
                .andExpect(jsonPath("$.data.items[0].scoreAway").value(nullValue()));
    }

    private Long targetPlayer(String phone, String name, int jersey) {
        createPlayerUser(phone, name, jersey, 1);
        return playerId(phone);
    }

    private Long pendingUser(String phone) {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 0)", phone);
        Long userId = jdbc.queryForObject("SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, roleId("GUEST"));
        return userId;
    }

    private Long disabledUser(String phone) {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 2)", phone);
        return jdbc.queryForObject("SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
    }

    private Long otherTeamPlayer(String phone, String name) {
        Long userId = insertUser(phone, "PLAYER");
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, jersey, type, position, skill)
                VALUES (2, ?, ?, 40, 1, 1, 3)
                """, userId, name);
        return jdbc.queryForObject("SELECT id FROM player WHERE user_id = ?", Long.class, userId);
    }

    private void insertMatch(long id, long teamId, String season, int status, String startAt,
                             Integer scoreHome, Integer scoreAway) {
        int number = (int) (id - 9000);
        jdbc.update("""
                INSERT INTO team_match (id, team_id, title, type, format, start_at, end_at,
                    signup_deadline, cancel_lock, venue, season, home_team_name, away_team_name,
                    status, capacity, score_home, score_away, season_match_no, total_match_no, created_by)
                VALUES (?, ?, 'P202测试比赛', 1, '8人制', ?, DATE_ADD(?, INTERVAL 2 HOUR),
                    DATE_SUB(?, INTERVAL 1 DAY), DATE_SUB(?, INTERVAL 2 HOUR), '测试场地', ?,
                    '橙队', '兰队', ?, 30, ?, ?, ?, ?, 1)
                """, id, teamId, startAt, startAt, startAt, startAt, season, status,
                scoreHome, scoreAway, number, number);
    }

    private void register(long matchId, long playerId, int status) {
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, 1, ?, NOW())
                """, matchId, playerId, status);
    }

    private void event(long id, long matchId, int team, int type, Long playerId, Long assistId) {
        jdbc.update("""
                INSERT INTO match_event (id, match_id, team, type, player_id, assist_player_id,
                    minute, half, penalty, created_by)
                VALUES (?, ?, ?, ?, ?, ?, 10, 0, 0, 1)
                """, id, matchId, team, type, playerId, assistId);
    }

    private String twoYearsAgo() {
        return com.yunhefc.common.time.ShanghaiTime.now()
                .minusYears(2)
                .withHour(10)
                .withMinute(0)
                .withSecond(0)
                .withNano(0)
                .toString();
    }
}
