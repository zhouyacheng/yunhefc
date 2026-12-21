package com.yunhefc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yunhefc.common.time.ShanghaiTime;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

/**
 * 相互配合（助攻）COOP-01：公开只读、口径（已结束未取消/GOAL+助攻/正式×正式/外挂总计）。
 */
class CooperationIT extends AccountITSupport {

    private static final String PATH = "/api/v1/c/team/cooperation";

    @Test
    void publicAggregatesFinishedMatchesAndReportsGuestTotals() throws Exception {
        Long aId = playerIdAfterCreate("13900000901", "配合甲", 10, 1);
        Long bId = playerIdAfterCreate("13900000902", "配合乙", 7, 1);
        Long guestUser = insertUser("13900000903", "GUEST");
        Long guestId = insertPlayer(guestUser, "配合外挂", 30, 0);

        insertMatch(9601L, 4, 1);
        insertMatch(9602L, 6, 2);
        insertMatch(9603L, 0, 3);
        event(9601L, 0, bId, aId);
        event(9601L, 0, bId, aId);
        event(9601L, 0, aId, bId);
        event(9601L, 0, guestId, aId);
        event(9601L, 0, aId, guestId);
        event(9601L, 1, bId, aId);
        event(9601L, 0, bId, null);
        // 已取消与未完赛比赛的事件不计。
        event(9602L, 0, bId, aId);
        event(9603L, 0, bId, aId);

        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.totalAssists").value(5))
                .andExpect(jsonPath("$.data.guestInvolvedAssists").value(2))
                .andExpect(jsonPath("$.data.players.length()").value(2))
                .andExpect(jsonPath("$.data.players[0].playerId").value(aId))
                .andExpect(jsonPath("$.data.players[0].name").value("配合甲"))
                .andExpect(jsonPath("$.data.players[0].jersey").value(10))
                .andExpect(jsonPath("$.data.players[0].assists").value(3))
                .andExpect(jsonPath("$.data.players[0].assistedGoals").value(2))
                .andExpect(jsonPath("$.data.players[1].playerId").value(bId))
                .andExpect(jsonPath("$.data.players[1].assists").value(1))
                .andExpect(jsonPath("$.data.players[1].assistedGoals").value(2))
                .andExpect(jsonPath("$.data.cells.length()").value(2))
                .andExpect(jsonPath("$.data.cells[0].fromPlayerId").value(aId))
                .andExpect(jsonPath("$.data.cells[0].toPlayerId").value(bId))
                .andExpect(jsonPath("$.data.cells[0].count").value(2))
                .andExpect(jsonPath("$.data.cells[1].fromPlayerId").value(bId))
                .andExpect(jsonPath("$.data.cells[1].count").value(1))
                .andExpect(jsonPath("$.data.topPairs.length()").value(1))
                .andExpect(jsonPath("$.data.topPairs[0].firstPlayerId").value(aId))
                .andExpect(jsonPath("$.data.topPairs[0].secondPlayerId").value(bId))
                .andExpect(jsonPath("$.data.topPairs[0].total").value(3))
                .andExpect(jsonPath("$.data.topPairs[0].firstToSecond").value(2))
                .andExpect(jsonPath("$.data.topPairs[0].secondToFirst").value(1));
    }

    @Test
    void emptyWhenNoFinishedMatchesWithAssists() throws Exception {
        insertMatch(9611L, 0, 1);
        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.players.length()").value(0))
                .andExpect(jsonPath("$.data.cells.length()").value(0))
                .andExpect(jsonPath("$.data.topPairs.length()").value(0))
                .andExpect(jsonPath("$.data.totalAssists").value(0))
                .andExpect(jsonPath("$.data.guestInvolvedAssists").value(0));
    }

    @Test
    void departedFormalPlayersRemainInMatrixAndDeletedEventsAreIgnored() throws Exception {
        Long aId = playerIdAfterCreate("13900000921", "离队甲", 11, 1);
        Long bId = playerIdAfterCreate("13900000922", "在队乙", 12, 1);
        // 账号已注销但球员档案保留（P-233）。
        jdbc.update("UPDATE app_user SET status = 3 WHERE id = (SELECT user_id FROM player WHERE id = ?)",
                aId);

        insertMatch(9621L, 4, 1);
        event(9621L, 0, bId, aId);
        event(9621L, 0, aId, bId);
        // 软删除事件不计。
        jdbc.update("""
                INSERT INTO match_event (match_id, team, type, player_id, assist_player_id,
                    minute, half, penalty, created_by, is_deleted, deleted_at)
                VALUES (9621, 0, 0, ?, ?, 20, 1, 0, 1, 1, NOW())
                """, bId, aId);

        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAssists").value(2))
                .andExpect(jsonPath("$.data.players.length()").value(2))
                .andExpect(jsonPath("$.data.topPairs[0].total").value(2))
                .andExpect(jsonPath("$.data.topPairs[0].firstToSecond").value(1))
                .andExpect(jsonPath("$.data.topPairs[0].secondToFirst").value(1));
    }

    @Test
    void missingPlayerProfileFallsBackToPlayerIdLabel() throws Exception {
        Long formalId = playerIdAfterCreate("13900000931", "保留甲", 15, 1);
        Long deletedProfileId = playerIdAfterCreate("13900000932", "已删档案", 16, 1);
        createPlayerUser("13900000933", "保留乙", 17, 1);
        Long otherId = playerId("13900000933");
        jdbc.update("UPDATE player SET is_deleted = 1 WHERE id = ?", deletedProfileId);

        insertMatch(9631L, 4, 1);
        event(9631L, 0, formalId, deletedProfileId);
        event(9631L, 0, otherId, deletedProfileId);

        mockMvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.players.length()").value(3))
                .andExpect(jsonPath("$.data.players[0].name").value("球员 #" + deletedProfileId))
                .andExpect(jsonPath("$.data.players[0].jersey").doesNotExist())
                .andExpect(jsonPath("$.data.players[0].assists").value(2))
                .andExpect(jsonPath("$.data.players[0].assistedGoals").value(0))
                .andExpect(jsonPath("$.data.topPairs.length()").value(2))
                .andExpect(jsonPath("$.data.totalAssists").value(2))
                .andExpect(jsonPath("$.data.guestInvolvedAssists").value(0));
    }

    private Long playerIdAfterCreate(String phone, String name, int jersey, int type) {
        createPlayerUser(phone, name, jersey, type);
        return playerId(phone);
    }

    private void insertMatch(long id, int status, int offset) {
        LocalDateTime startAt = ShanghaiTime.now().plusDays(offset);
        String start = startAt.toString();
        jdbc.update("""
                INSERT INTO team_match (id, team_id, title, type, format, start_at, end_at,
                    signup_deadline, cancel_lock, venue, season, home_team_name, away_team_name,
                    status, capacity, season_match_no, total_match_no, created_by)
                VALUES (?, 1, '配合测试比赛', 1, '8人制', ?, DATE_ADD(?, INTERVAL 2 HOUR),
                    DATE_SUB(?, INTERVAL 1 DAY), DATE_SUB(?, INTERVAL 2 HOUR), '测试场地', '2026',
                    '橙队', '兰队', ?, 30, ?, ?, 1)
                """, id, start, start, start, start, status, (int) (id - 9500), (int) (id - 9500));
    }

    private void event(long matchId, int type, Long playerId, Long assistPlayerId) {
        jdbc.update("""
                INSERT INTO match_event (match_id, team, type, player_id, assist_player_id,
                    minute, half, penalty, created_by)
                VALUES (?, 0, ?, ?, ?, 10, 1, 0, 1)
                """, matchId, type, playerId, assistPlayerId);
    }
}
