package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import com.yunhefc.common.time.ShanghaiTime;

class RegistrationAdminRemoveIT extends IntegrationTestSupport {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdMatchIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long matchId : createdMatchIds) {
            deleteAttendanceByMatch(matchId);
            jdbc.update("DELETE FROM registration WHERE match_id = ?", matchId);
            jdbc.update("DELETE FROM team_match WHERE id = ?", matchId);
        }
        for (Long userId : createdUserIds) {
            jdbc.update("DELETE FROM player WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM user_role WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM app_user WHERE id = ?", userId);
        }
    }

    @Test
    void removingConfirmedRegistrationPromotesEarliestWaitlistedAndAudits() throws Exception {
        Cookie admin = bAdminLogin("13900001201");
        Cookie confirmed = playerLogin("13900001202", "移除确认");
        Cookie earlier = playerLogin("13900001203", "递补早");
        Cookie later = playerLogin("13900001204", "递补晚");
        Long matchId = createMatch(admin, "M04移除递补", "2099-08-01T20:00:00");
        setCapacities(matchId, 1, 1, 2);

        signup(confirmed, matchId).andExpect(status().isOk());
        signup(earlier, matchId).andExpect(jsonPath("$.data.registration.status").value(1));
        signup(later, matchId).andExpect(jsonPath("$.data.registration.status").value(1));
        Long registrationId = registrationId(matchId, "13900001202");

        remove(admin, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.removed").value(true))
                .andExpect(jsonPath("$.data.promoted").value(true))
                .andExpect(jsonPath("$.data.promotedPlayerId").value(playerId("13900001203")));

        Long adminId = userId("13900001201");
        assertThat(statusOf(matchId, "13900001202")).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT cancelled_by FROM registration
                WHERE match_id = ? AND player_id = ? AND status = 3
                """, Long.class, matchId, playerId("13900001202"))).isEqualTo(adminId);
        assertThat(jdbc.queryForObject("""
                SELECT cancelled_at FROM registration
                WHERE match_id = ? AND player_id = ? AND status = 3
                """, Object.class, matchId, playerId("13900001202"))).isNotNull();
        assertThat(jdbc.queryForObject("""
                SELECT is_deleted FROM registration WHERE id = ?
                """, Integer.class, registrationId)).isZero();
        assertThat(statusOf(matchId, "13900001203")).isEqualTo(0);
        assertThat(statusOf(matchId, "13900001204")).isEqualTo(1);

        Map<String, Object> audit = jdbc.queryForMap("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) AS action,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType')) AS target_type,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.beforeJson')) AS before_json,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')) AS after_json
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                ORDER BY id DESC LIMIT 1
                """, registrationId);
        assertThat(audit.get("action")).isEqualTo("REGISTRATION_REMOVE");
        assertThat(audit.get("target_type")).isEqualTo("REGISTRATION");
        assertThat((String) audit.get("before_json")).contains("\"status\":0");
        assertThat((String) audit.get("after_json"))
                .contains("\"status\":3",
                        "\"promoted\":true",
                        "\"promotedPlayerId\":" + playerId("13900001203"),
                        "\"attendanceRemoved\":false");
    }

    @Test
    void removingRegistrationSoftDeletesMatchAttendanceAndCanReviveOnReturn() throws Exception {
        Cookie admin = bAdminLogin("13900001222");
        Cookie player = playerLogin("13900001223", "移除清考勤");
        Long matchId = createMatch(admin, "M04移除清考勤", "2099-08-08T20:00:00");
        setCapacities(matchId, 2, 1, 2);
        signup(player, matchId).andExpect(status().isOk());
        Long registrationId = registrationId(matchId, "13900001223");
        Long playerId = playerId("13900001223");
        markAttendance(admin, matchId, playerId, 0).andExpect(status().isOk());
        Long attendanceId = attendanceId(matchId, playerId);

        remove(admin, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed").value(true));

        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM attendance WHERE id = ?", Integer.class, attendanceId))
                .isEqualTo(1);
        mockMvc.perform(get("/api/v1/b/matches/" + matchId + "/attendance").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
        Map<String, Object> audit = jdbc.queryForMap("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')) AS after_json
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'REGISTRATION_REMOVE'
                ORDER BY id DESC LIMIT 1
                """, registrationId);
        assertThat((String) audit.get("after_json")).contains("\"attendanceRemoved\":true");

        // 重新报名并记录考勤时复用原行复活，不产生重复记录。
        signup(player, matchId).andExpect(status().isOk());
        markAttendance(admin, matchId, playerId, 1).andExpect(status().isOk());
        assertThat(attendanceId(matchId, playerId)).isEqualTo(attendanceId);
        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM attendance WHERE id = ?", Integer.class, attendanceId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT status FROM attendance WHERE id = ?", Integer.class, attendanceId))
                .isEqualTo(1);
    }

    @Test
    void removingWaitlistedRegistrationDoesNotPromote() throws Exception {
        Cookie admin = bAdminLogin("13900001205");
        Cookie confirmed = playerLogin("13900001206", "候补外确认");
        Cookie waitlisted = playerLogin("13900001207", "移除候补");
        Cookie next = playerLogin("13900001208", "候补次位");
        Long matchId = createMatch(admin, "M04移除候补", "2099-08-02T20:00:00");
        setCapacities(matchId, 1, 1, 2);

        signup(confirmed, matchId).andExpect(status().isOk());
        signup(waitlisted, matchId).andExpect(jsonPath("$.data.registration.status").value(1));
        signup(next, matchId).andExpect(jsonPath("$.data.registration.status").value(1));
        Long waitlistedPlayerId = playerId("13900001207");
        markTempAttendance(admin, matchId, waitlistedPlayerId).andExpect(status().isOk());
        Long attendanceId = attendanceId(matchId, waitlistedPlayerId);
        Long waitlistedRegistrationId = registrationId(matchId, "13900001207");

        remove(admin, waitlistedRegistrationId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed").value(true))
                .andExpect(jsonPath("$.data.promoted").value(false))
                .andExpect(jsonPath("$.data.promotedPlayerId").doesNotExist());

        assertThat(statusOf(matchId, "13900001207")).isEqualTo(3);
        assertThat(statusOf(matchId, "13900001206")).isEqualTo(0);
        assertThat(statusOf(matchId, "13900001208")).isEqualTo(1);
        assertThat(countStatus(matchId, 0)).isEqualTo(1);
        assertThat(countStatus(matchId, 1)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM attendance WHERE id = ?", Integer.class, attendanceId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'REGISTRATION_REMOVE'
                ORDER BY id DESC LIMIT 1
                """, String.class, waitlistedRegistrationId))
                .contains("\"attendanceRemoved\":true");
    }

    @Test
    void removingRegistrationForCrossTeamPlayerRollsBackByIdentityGuard() throws Exception {
        Cookie admin = bAdminLogin("13900001224");
        Long crossTeamUserId = insertUser("13900001225", 1, roleId("PLAYER"));
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, type, position, skill)
                VALUES (2, ?, ?, 1, 1, 3)
                """, crossTeamUserId, "跨队守卫");
        Long matchId = createMatch(admin, "M04跨队考勤守卫", "2099-08-09T20:00:00");
        Long crossPlayerId = playerId("13900001225");
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, 1, 0, '2026-11-01 08:00:00')
                """, matchId, crossPlayerId);
        Long registrationId = jdbc.queryForObject(
                "SELECT id FROM registration WHERE match_id = ? AND player_id = ?",
                Long.class, matchId, crossPlayerId);
        jdbc.update("""
                INSERT INTO attendance (match_id, player_id, status, source, recorded_at)
                VALUES (?, ?, 0, 1, '2026-11-01 10:00:00')
                """, matchId, crossPlayerId);

        remove(admin, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        assertThat(jdbc.queryForObject(
                "SELECT status FROM registration WHERE id = ?", Integer.class, registrationId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM attendance WHERE match_id = ? AND player_id = ?",
                Integer.class, matchId, crossPlayerId)).isZero();
    }

    @Test
    void removingTerminalRegistrationIsRejected() throws Exception {
        Cookie admin = bAdminLogin("13900001209");
        Cookie player = playerLogin("13900001210", "终态报名");
        Long matchId = createMatch(admin, "M04终态报名", "2099-08-03T20:00:00");
        setCapacities(matchId, 2, 1, 2);
        signup(player, matchId).andExpect(status().isOk());
        Long registrationId = registrationId(matchId, "13900001210");

        for (int terminal : List.of(2, 3)) {
            jdbc.update("UPDATE registration SET status = ? WHERE id = ?", terminal, registrationId);
            remove(admin, registrationId, UUID.randomUUID().toString())
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(40905));
            assertThat(jdbc.queryForObject(
                    "SELECT status FROM registration WHERE id = ?", Integer.class, registrationId))
                    .isEqualTo(terminal);
        }
    }

    @Test
    void removingRegistrationFromCancelledMatchIsRejected() throws Exception {
        Cookie admin = bAdminLogin("13900001211");
        Cookie player = playerLogin("13900001212", "终态比赛");
        Long matchId = createMatch(admin, "M04已取消比赛", "2099-08-04T20:00:00");
        setCapacities(matchId, 2, 1, 2);
        signup(player, matchId).andExpect(status().isOk());
        jdbc.update("UPDATE team_match SET status = 6, manual_status = 1 WHERE id = ?", matchId);

        Long registrationId = registrationId(matchId, "13900001212");
        remove(admin, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40905));
        assertThat(jdbc.queryForObject(
                "SELECT status FROM registration WHERE id = ?", Integer.class, registrationId))
                .isEqualTo(0);
    }

    @Test
    void removingRegistrationFromFinishedMatchCleansMatchDataAndRefreshesStats()
            throws Exception {
        Cookie admin = bAdminLogin("13900001231");
        Cookie removedPlayer = playerLogin("13900001232", "已结束移除");
        Cookie teammate = playerLogin("13900001233", "已结束队友");
        Cookie waitlisted = playerLogin("13900001234", "已结束候补");
        Long matchId = createMatch(admin, "M04已结束移除", "2099-08-10T20:00:00");
        setCapacities(matchId, 2, 0, 2);
        signup(removedPlayer, matchId).andExpect(status().isOk());
        signup(teammate, matchId).andExpect(status().isOk());
        signup(waitlisted, matchId).andExpect(jsonPath("$.data.registration.status").value(1));

        Long removedId = playerId("13900001232");
        Long teammateId = playerId("13900001233");
        Long adminId = userId("13900001231");
        Long registrationId = registrationId(matchId, "13900001232");
        markAttendance(admin, matchId, removedId, 0).andExpect(status().isOk());
        Long attendanceId = attendanceId(matchId, removedId);

        jdbc.update("""
                UPDATE team_match SET status = 4, manual_status = 1,
                    score_home = 1, score_away = 2, start_at = ?, end_at = ?
                WHERE id = ?
                """, ShanghaiTime.now().minusHours(4), ShanghaiTime.now().minusHours(2), matchId);

        // 事件：A 进球（B 助攻）、A 助攻（B 进球）、A 黄牌、A 换下；B 另有一球与黄牌不受影响。
        Long goalByRemoved = insertEvent(matchId, 0, 0, removedId, teammateId, null, null,
                10, 0, adminId);
        Long goalAssistedByRemoved = insertEvent(matchId, 1, 0, teammateId, removedId, null, null,
                20, 0, adminId);
        Long cardRemoved = insertEvent(matchId, 0, 3, removedId, null, null, null,
                30, 0, adminId);
        Long subOutRemoved = insertEvent(matchId, 0, 2, null, null, teammateId, removedId,
                40, 1, adminId);
        Long goalByTeammate = insertEvent(matchId, 1, 0, teammateId, null, null, null,
                50, 1, adminId);
        Long cardTeammate = insertEvent(matchId, 1, 3, teammateId, null, null, null,
                60, 1, adminId);

        Long templateId = jdbc.queryForObject(
                "SELECT id FROM formation_template WHERE is_preset = 1 ORDER BY id LIMIT 1",
                Long.class);
        jdbc.update("""
                INSERT INTO lineup (match_id, side, formation_template_id, version)
                VALUES (?, 0, ?, 0)
                """, matchId, templateId);
        Long lineupId = jdbc.queryForObject(
                "SELECT id FROM lineup WHERE match_id = ? AND side = 0", Long.class, matchId);
        Long removedSlotId = insertLineupSlot(lineupId, "gk", 0, removedId, 0);
        Long teammateSlotId = insertLineupSlot(lineupId, "d1", 0, teammateId, 1);

        jdbc.update("""
                INSERT INTO match_grouping (match_id, strategy, manual_weight, auto_weight,
                    roster_fingerprint, generated_at, saved_at, created_by)
                VALUES (?, 0, 100.00, 0.00, ?, NOW(3), NOW(3), ?)
                """, matchId, "a".repeat(64), adminId);
        Long groupingId = jdbc.queryForObject(
                "SELECT id FROM match_grouping WHERE match_id = ?", Long.class, matchId);
        jdbc.update("""
                INSERT INTO match_grouping_player (grouping_id, player_id, team, is_captain)
                VALUES (?, ?, 0, 1), (?, ?, 1, 0)
                """, groupingId, removedId, groupingId, teammateId);

        // 预置陈旧汇总与相互配合快照；移除后由提交事件监听器立即重算覆盖。
        for (Long playerId : List.of(removedId, teammateId)) {
            jdbc.update("""
                    INSERT INTO player_stats_summary (team_id, player_id, season, appearances, goals,
                        assists, own_goals, internal_appearances, internal_wins)
                    VALUES (1, ?, '2099', 9, 9, 9, 9, 9, 9)
                    """, playerId);
        }
        jdbc.update("""
                INSERT INTO cooperation_stats (team_id, payload, computed_at)
                VALUES (1, CAST(? AS JSON), NOW(3))
                """, "{\"players\":[],\"cells\":[],\"topPairs\":[],\"totalAssists\":9,"
                        + "\"guestInvolvedAssists\":0}");
        mockMvc.perform(get("/api/v1/c/team/cooperation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAssists").value(9));

        remove(admin, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.removed").value(true))
                .andExpect(jsonPath("$.data.promoted").value(false))
                .andExpect(jsonPath("$.data.promotedPlayerId").doesNotExist());

        // 已结束场次不递补候补；报名终态、考勤软删除。
        assertThat(statusOf(matchId, "13900001232")).isEqualTo(3);
        assertThat(statusOf(matchId, "13900001233")).isEqualTo(0);
        assertThat(statusOf(matchId, "13900001234")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM attendance WHERE id = ?", Integer.class, attendanceId))
                .isEqualTo(1);

        // 主球员/换人事件软删除；仅助攻事件清空助攻并保留进球人事件；无关事件保留。
        for (Long eventId : List.of(goalByRemoved, cardRemoved, subOutRemoved)) {
            Map<String, Object> event = jdbc.queryForMap("""
                    SELECT is_deleted, deleted_at, deleted_by, version FROM match_event WHERE id = ?
                    """, eventId);
            assertThat(((Number) event.get("is_deleted")).intValue()).isEqualTo(1);
            assertThat(event.get("deleted_at")).isNotNull();
            assertThat(((Number) event.get("deleted_by")).longValue()).isEqualTo(adminId);
            assertThat(((Number) event.get("version")).intValue()).isEqualTo(1);
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM event_history WHERE event_id = ? AND action = 2
                    """, Integer.class, eventId)).isEqualTo(1);
        }
        Map<String, Object> clearedAssist = jdbc.queryForMap("""
                SELECT is_deleted, deleted_at, assist_player_id, version
                FROM match_event WHERE id = ?
                """, goalAssistedByRemoved);
        assertThat(((Number) clearedAssist.get("is_deleted")).intValue()).isZero();
        assertThat(clearedAssist.get("deleted_at")).isNull();
        assertThat(clearedAssist.get("assist_player_id")).isNull();
        assertThat(((Number) clearedAssist.get("version")).intValue()).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM event_history WHERE event_id = ? AND action = 1
                """, Integer.class, goalAssistedByRemoved)).isEqualTo(1);
        for (Long eventId : List.of(goalByTeammate, cardTeammate)) {
            assertThat(jdbc.queryForObject(
                    "SELECT is_deleted FROM match_event WHERE id = ?", Integer.class, eventId))
                    .isZero();
            assertThat(jdbc.queryForObject(
                    "SELECT version FROM match_event WHERE id = ?", Integer.class, eventId))
                    .isZero();
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM event_history WHERE event_id = ?
                    """, Integer.class, eventId)).isZero();
        }

        // 阵容槽位与分组成员清理，其余保留。
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM lineup_slot WHERE id = ?", Integer.class, removedSlotId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM lineup_slot WHERE id = ?", Integer.class, teammateSlotId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT version FROM lineup WHERE id = ?", Integer.class, lineupId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM match_grouping_player WHERE grouping_id = ? AND player_id = ?",
                Integer.class, groupingId, removedId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM match_grouping_player WHERE grouping_id = ? AND player_id = ?",
                Integer.class, groupingId, teammateId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM match_grouping_player
                WHERE grouping_id = ? AND team = 0 AND is_captain = 1
                """, Integer.class, groupingId)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM match_grouping WHERE id = ?", Integer.class, groupingId))
                .isEqualTo(1);

        Map<String, Object> audit = jdbc.queryForMap("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')) AS after_json
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'REGISTRATION_REMOVE'
                ORDER BY id DESC LIMIT 1
                """, registrationId);
        assertThat((String) audit.get("after_json"))
                .contains("\"promoted\":false",
                        "\"attendanceRemoved\":true",
                        "\"eventsRemoved\":3",
                        "\"eventAssistsCleared\":1",
                        "\"lineupCleared\":true",
                        "\"groupingRemoved\":true");

        // 移除事务提交后立即重算汇总与相互配合，无需等待定时任务。
        assertThat(stat(removedId, "appearances")).isZero();
        assertThat(stat(removedId, "goals")).isZero();
        assertThat(stat(removedId, "assists")).isZero();
        assertThat(stat(removedId, "internal_appearances")).isZero();
        assertThat(stat(removedId, "internal_wins")).isZero();
        assertThat(stat(teammateId, "appearances")).isEqualTo(1);
        assertThat(stat(teammateId, "goals")).isEqualTo(2);
        assertThat(stat(teammateId, "assists")).isZero();
        mockMvc.perform(get("/api/v1/c/team/cooperation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAssists").value(0));
        mockMvc.perform(get("/api/v1/c/team/players/" + removedId + "/matches")
                        .queryParam("season", "2099"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void removingRegistrationFromInProgressMatchKeepsMatchDataAndPromotes() throws Exception {
        Cookie admin = bAdminLogin("13900001241");
        Cookie removedPlayer = playerLogin("13900001242", "进行中移除");
        Cookie waitlisted = playerLogin("13900001243", "进行中候补");
        Long matchId = createMatch(admin, "M04进行中移除", "2099-08-11T20:00:00");
        setCapacities(matchId, 1, 0, 2);
        signup(removedPlayer, matchId).andExpect(status().isOk());
        signup(waitlisted, matchId).andExpect(jsonPath("$.data.registration.status").value(1));

        Long removedId = playerId("13900001242");
        Long waitlistedId = playerId("13900001243");
        Long registrationId = registrationId(matchId, "13900001242");
        jdbc.update("UPDATE team_match SET status = 3, manual_status = 1 WHERE id = ?", matchId);
        Long eventId = insertEvent(matchId, 0, 0, removedId, null, null, null, 10, 0,
                userId("13900001241"));
        markAttendance(admin, matchId, removedId, 0).andExpect(status().isOk());
        Long attendanceId = attendanceId(matchId, removedId);

        remove(admin, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed").value(true))
                .andExpect(jsonPath("$.data.promoted").value(true))
                .andExpect(jsonPath("$.data.promotedPlayerId").value(waitlistedId));

        assertThat(statusOf(matchId, "13900001242")).isEqualTo(3);
        assertThat(statusOf(matchId, "13900001243")).isEqualTo(0);
        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM attendance WHERE id = ?", Integer.class, attendanceId))
                .isEqualTo(1);
        // 进行中比赛移除维持现状：不清理事件、阵容与分组。
        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM match_event WHERE id = ?", Integer.class, eventId))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT version FROM match_event WHERE id = ?", Integer.class, eventId))
                .isZero();
    }

    private Long insertEvent(Long matchId, int team, int type, Long playerId, Long assistId,
                             Long inId, Long outId, int minute, int half, Long createdBy) {
        jdbc.update("""
                INSERT INTO match_event (match_id, team, type, player_id, assist_player_id,
                    in_player_id, out_player_id, minute, half, penalty, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)
                """, matchId, team, type, playerId, assistId, inId, outId, minute, half, createdBy);
        return jdbc.queryForObject(
                "SELECT id FROM match_event WHERE match_id = ? AND minute = ? AND half = ?",
                Long.class, matchId, minute, half);
    }

    private Long insertLineupSlot(Long lineupId, String slotKey, int slotType, Long playerId,
                                  int sortOrder) {
        jdbc.update("""
                INSERT INTO lineup_slot (lineup_id, slot_key, slot_type, player_id, sort_order)
                VALUES (?, ?, ?, ?, ?)
                """, lineupId, slotKey, slotType, playerId, sortOrder);
        return jdbc.queryForObject(
                "SELECT id FROM lineup_slot WHERE lineup_id = ? AND slot_key = ?",
                Long.class, lineupId, slotKey);
    }

    private int stat(Long playerId, String column) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT appearances, goals, assists, internal_appearances, internal_wins
                FROM player_stats_summary
                WHERE team_id = 1 AND player_id = ? AND season = '2099'
                """, playerId);
        return ((Number) row.get(column)).intValue();
    }

    @Test
    void removingMissingOrCrossTeamRegistrationIsNotFound() throws Exception {
        Cookie admin = bAdminLogin("13900001213");
        Cookie player = playerLogin("13900001214", "跨队移除");
        Long matchId = createMatch(admin, "M04跨队移除", "2099-08-05T20:00:00");
        signup(player, matchId).andExpect(status().isOk());
        Long registrationId = registrationId(matchId, "13900001214");

        remove(admin, 999999999L, UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        jdbc.update("UPDATE team_match SET team_id = 2 WHERE id = ?", matchId);
        remove(admin, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        assertThat(jdbc.queryForObject(
                "SELECT status FROM registration WHERE id = ?", Integer.class, registrationId))
                .isEqualTo(0);
    }

    @Test
    void removalEnforcesPermissionAndIdempotency() throws Exception {
        Cookie admin = bAdminLogin("13900001215");
        Cookie confirmed = playerLogin("13900001216", "移除幂等确认");
        Cookie waitlisted = playerLogin("13900001217", "移除幂等候补");
        Long matchId = createMatch(admin, "M04移除幂等", "2099-08-06T20:00:00");
        setCapacities(matchId, 1, 1, 2);
        signup(confirmed, matchId).andExpect(status().isOk());
        signup(waitlisted, matchId).andExpect(jsonPath("$.data.registration.status").value(1));
        Long registrationId = registrationId(matchId, "13900001216");

        Long viewerRole = insertRole("M04_REMOVE_VIEWER", "attendance:view:any");
        Cookie viewer = insertBAndLogin("13900001218", viewerRole, "Viewer123!");
        remove(viewer, registrationId, UUID.randomUUID().toString())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        mockMvc.perform(delete("/api/v1/b/registrations/" + registrationId)
                        .cookie(admin)
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        String key = registrationId + "-remove-replay";
        remove(admin, registrationId, key)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed").value(true))
                .andExpect(jsonPath("$.data.promoted").value(true));
        remove(admin, registrationId, key)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.removed").value(true))
                .andExpect(jsonPath("$.data.promoted").value(true))
                .andExpect(jsonPath("$.data.promotedPlayerId").value(playerId("13900001217")));

        assertThat(countStatus(matchId, 3)).isEqualTo(1);
        assertThat(countStatus(matchId, 0)).isEqualTo(1);
        assertThat(countStatus(matchId, 1)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'REGISTRATION_REMOVE'
                """, Integer.class, registrationId)).isEqualTo(1);
    }

    @Test
    void concurrentRemovesOfSameRegistrationRemoveAndPromoteOnce() throws Exception {
        Cookie admin = bAdminLogin("13900001219");
        Cookie confirmed = playerLogin("13900001220", "并发移除确认");
        Cookie waitlisted = playerLogin("13900001221", "并发移除候补");
        Long matchId = createMatch(admin, "M04并发移除", "2099-08-07T20:00:00");
        setCapacities(matchId, 1, 1, 2);
        signup(confirmed, matchId).andExpect(status().isOk());
        signup(waitlisted, matchId).andExpect(jsonPath("$.data.registration.status").value(1));
        Long registrationId = registrationId(matchId, "13900001220");

        List<Integer> statuses = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return remove(admin, registrationId, UUID.randomUUID().toString()).andReturn();
                }));
            }
            ready.await();
            start.countDown();
            for (Future<MvcResult> result : results) {
                statuses.add(result.get().getResponse().getStatus());
            }
        } finally {
            executor.shutdownNow();
        }

        // 后到者拿到比赛锁后以当前读复核到终态，返回 40905，不再重复移除/递补。
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(countStatus(matchId, 3)).isEqualTo(1);
        assertThat(countStatus(matchId, 0)).isEqualTo(1);
        assertThat(countStatus(matchId, 1)).isZero();
        assertThat(statusOf(matchId, "13900001221")).isEqualTo(0);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'REGISTRATION_REMOVE'
                """, Integer.class, registrationId)).isEqualTo(1);
    }

    private ResultActions remove(Cookie cookie, Long registrationId, String idempotencyKey)
            throws Exception {
        return mockMvc.perform(delete("/api/v1/b/registrations/" + registrationId)
                .cookie(cookie)
                .with(csrf())
                .header("Idempotency-Key", idempotencyKey));
    }

    private ResultActions signup(Cookie cookie, Long matchId) throws Exception {
        return mockMvc.perform(post("/api/v1/c/matches/" + matchId + "/registrations")
                .cookie(cookie)
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString()));
    }

    private ResultActions markTempAttendance(Cookie admin, Long matchId, Long playerId)
            throws Exception {
        return mockMvc.perform(post("/api/v1/b/matches/" + matchId + "/attendance/temp")
                .cookie(admin)
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerId\":%d}".formatted(playerId)));
    }

    private Long attendanceId(Long matchId, Long playerId) {
        return jdbc.queryForObject(
                "SELECT id FROM attendance WHERE match_id = ? AND player_id = ?",
                Long.class, matchId, playerId);
    }

    private Long registrationId(Long matchId, String phone) {
        return jdbc.queryForObject("""
                SELECT r.id FROM registration r
                JOIN player p ON p.id = r.player_id
                JOIN app_user u ON u.id = p.user_id
                WHERE r.match_id = ? AND u.phone = ? AND r.is_deleted = 0
                ORDER BY r.id DESC LIMIT 1
                """, Long.class, matchId, phone);
    }

    private int statusOf(Long matchId, String phone) {
        return jdbc.queryForObject("""
                SELECT r.status FROM registration r
                JOIN player p ON p.id = r.player_id
                JOIN app_user u ON u.id = p.user_id
                WHERE r.match_id = ? AND u.phone = ? AND r.is_deleted = 0
                ORDER BY r.id DESC LIMIT 1
                """, Integer.class, matchId, phone);
    }

    private int countStatus(Long matchId, int status) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM registration
                WHERE match_id = ? AND status = ? AND is_deleted = 0
                """, Integer.class, matchId, status);
    }

    private void setCapacities(Long matchId, int capacity, int guestCapacity, int waitlistCapacity) {
        jdbc.update("""
                UPDATE team_match
                SET capacity = ?, guest_capacity = ?, waitlist_capacity = ?
                WHERE id = ?
                """, capacity, guestCapacity, waitlistCapacity, matchId);
    }

    private Long createMatch(Cookie admin, String title, String startAt) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/b/matches")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"%s","type":1,"season":"2099","startAt":"%s","endAt":"%s",
                                 "venue":"聚龙足球场","homeTeamName":"橙队","awayTeamName":"兰队"}
                                """.formatted(title, local(startAt), local(
                                ShanghaiTime.parseLenient(startAt).plusHours(2).toString()))))
                .andExpect(status().isOk())
                .andReturn();
        Long matchId = JsonPath.<Number>read(
                result.getResponse().getContentAsString(), "$.data.id").longValue();
        createdMatchIds.add(matchId);
        return matchId;
    }

    private LocalDateTime local(String localDateTime) {
        return ShanghaiTime.parseLenient(localDateTime);
    }

    private Cookie playerLogin(String phone, String name) throws Exception {
        insertPlayer(phone, name, 1, roleId("PLAYER"));
        return cLogin(phone, "Player123!");
    }

    private void insertPlayer(String phone, String name, int type, Long roleId) {
        Long userId = insertUser(phone, 1, roleId);
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, type, position, skill)
                VALUES (1, ?, ?, ?, 1, 3)
                """, userId, name, type);
    }

    private Long playerId(String phone) {
        return jdbc.queryForObject("""
                SELECT p.id FROM player p JOIN app_user u ON u.id = p.user_id WHERE u.phone = ?
                """, Long.class, phone);
    }

    private Long userId(String phone) {
        return jdbc.queryForObject("SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
    }

    private Cookie insertBAndLogin(String phone, Long roleId, String password) throws Exception {
        insertUser(phone, 1, roleId);
        return bLogin(phone, password);
    }

    private Long insertRole(String code, String permissionCode) {
        jdbc.update("INSERT INTO app_role (team_id, code, name, is_default) VALUES (1, ?, ?, 0)",
                code, code);
        Long roleId = roleId(code);
        jdbc.update("""
                INSERT INTO role_permission (role_id, permission_id)
                SELECT ?, id FROM permission WHERE code = ?
                """, roleId, permissionCode);
        return roleId;
    }

    private Long roleId(String code) {
        return jdbc.queryForObject(
                "SELECT id FROM app_role WHERE team_id = 1 AND code = ?", Long.class, code);
    }

    private Long insertUser(String phone, int status, Long roleId) {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, ?)", phone, status);
        Long userId = userId(phone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
        createdUserIds.add(userId);
        return userId;
    }

    private Cookie bAdminLogin(String phone) throws Exception {
        insertUser(phone, 1, roleId("ADMIN"));
        return bLogin(phone, "Admin123!");
    }

    private Cookie cLogin(String phone, String password) throws Exception {
        jdbc.update("UPDATE app_user SET password_hash = ? WHERE phone = ?",
                passwordEncoder.encode(password), phone);
        MvcResult result = mockMvc.perform(post("/api/v1/c/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"%s"}
                                """.formatted(phone, password)))
                .andExpect(status().isOk())
                .andReturn();
        return cookie(result, "YHFC_C");
    }

    private Cookie bLogin(String phone, String password) throws Exception {
        jdbc.update("UPDATE app_user SET password_hash = ? WHERE phone = ?",
                passwordEncoder.encode(password), phone);
        MvcResult result = mockMvc.perform(post("/api/v1/b/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"%s"}
                                """.formatted(phone, password)))
                .andExpect(status().isOk())
                .andReturn();
        return cookie(result, "YHFC_B");
    }
}
