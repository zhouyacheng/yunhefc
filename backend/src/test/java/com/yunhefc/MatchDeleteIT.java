package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.common.time.ShanghaiTime;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * MAT-15 比赛删除：任意状态伪删除、级联清理、审计、无通知、版本冲突。
 */
class MatchDeleteIT extends AccountITSupport {

    @Test
    void deleteCascadesDependentDataAndWritesAuditWithoutNotification() throws Exception {
        Cookie admin = bAdminLogin("13900009001");
        Long playerId = createPlayerUser("13900009002", "删除测试球员", 88, 1);
        Long matchId = createMatch(admin, "删除测试比赛");

        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status)
                VALUES (?, ?, 1, 0)
                """, matchId, playerId);
        jdbc.update("""
                INSERT INTO attendance (match_id, player_id, status, source)
                VALUES (?, ?, 0, 1)
                """, matchId, playerId);
        jdbc.update("""
                INSERT INTO match_event (match_id, team, type, player_id, minute, half, created_by)
                VALUES (?, 0, 0, ?, 10, 0, ?)
                """, matchId, playerId, userId("13900009001"));
        jdbc.update("""
                INSERT INTO lineup (match_id, side, formation_template_id, version)
                VALUES (?, 0, 1, 0)
                """, matchId);
        Long lineupId = jdbc.queryForObject(
                "SELECT id FROM lineup WHERE match_id = ? AND side = 0", Long.class, matchId);
        jdbc.update("""
                INSERT INTO lineup_slot (lineup_id, slot_key, slot_type, player_id, sort_order)
                VALUES (?, 'GK', 0, ?, 0)
                """, lineupId, playerId);
        jdbc.update("""
                INSERT INTO match_grouping (match_id, manual_weight, auto_weight, roster_fingerprint,
                                            generated_at, created_by)
                VALUES (?, 100.00, 0.00, 'fingerprint', ?, ?)
                """, matchId, ShanghaiTime.now(), userId("13900009001"));
        Long groupingId = jdbc.queryForObject(
                "SELECT id FROM match_grouping WHERE match_id = ?", Long.class, matchId);
        jdbc.update("""
                INSERT INTO match_grouping_player (grouping_id, player_id, team)
                VALUES (?, ?, 0)
                """, groupingId, playerId);
        jdbc.update("""
                INSERT INTO invite_link (team_id, type, token_hash, match_id, inviter_user_id,
                                         expires_at, used_count, status)
                VALUES (1, 1, ?, ?, ?, ?, 0, 0)
                """, "a".repeat(64), matchId, userId("13900009001"),
                ShanghaiTime.now().plusDays(1));
        jdbc.update("""
                INSERT INTO content_album (team_id, title, match_id, created_by)
                VALUES (1, '比赛相册', ?, ?)
                """, matchId, userId("13900009001"));
        String season = jdbc.queryForObject(
                "SELECT season FROM team_match WHERE id = ?", String.class, matchId);
        Integer seasonMatchNo = jdbc.queryForObject(
                "SELECT season_match_no FROM team_match WHERE id = ?", Integer.class, matchId);

        mockMvc.perform(delete("/api/v1/b/matches/" + matchId)
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        assertThat(count("SELECT COUNT(*) FROM team_match WHERE id = ? AND is_deleted = 1", matchId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM registration WHERE match_id = ? AND is_deleted = 1", matchId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM attendance WHERE match_id = ? AND is_deleted = 1", matchId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM match_event WHERE match_id = ? AND is_deleted = 1", matchId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM lineup WHERE match_id = ? AND is_deleted = 1", matchId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM lineup_slot WHERE lineup_id = ? AND is_deleted = 1", lineupId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM match_grouping WHERE match_id = ?", matchId)).isZero();
        assertThat(count("SELECT COUNT(*) FROM match_grouping_player WHERE grouping_id = ?", groupingId))
                .isZero();
        assertThat(count("SELECT COUNT(*) FROM invite_link WHERE match_id = ? AND status = 1", matchId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM content_album WHERE match_id = ?", matchId)).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'MATCH_DELETE'
                """, matchId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM outbox_event WHERE event_type = 'MATCH_CANCELLED' AND aggregate_id = ?",
                matchId)).isZero();
        assertThat(redisTemplate.opsForList().range("yunhefc:season:" + season, 0, -1))
                .doesNotContain(String.valueOf(seasonMatchNo));

        mockMvc.perform(get("/api/v1/b/matches/" + matchId).cookie(admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteRejectsStaleVersion() throws Exception {
        Cookie admin = bAdminLogin("13900009003");
        Long matchId = createMatch(admin, "版本冲突比赛");

        mockMvc.perform(delete("/api/v1/b/matches/" + matchId)
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":99}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));

        assertThat(count("SELECT COUNT(*) FROM team_match WHERE id = ? AND is_deleted = 0", matchId))
                .isEqualTo(1);
    }

    private Long createMatch(Cookie admin, String title) throws Exception {
        LocalDateTime startAt = ShanghaiTime.now().plusDays(2).withHour(20).withMinute(0)
                .withSecond(0).withNano(0);
        MvcResult result = mockMvc.perform(post("/api/v1/b/matches")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"%s","type":1,"startAt":"%s","endAt":"%s",
                                 "venue":"聚龙足球场","homeTeamName":"橙队","awayTeamName":"兰队"}
                                """.formatted(title, startAt, startAt.plusHours(2))))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.<Number>read(result.getResponse().getContentAsString(), "$.data.id").longValue();
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
