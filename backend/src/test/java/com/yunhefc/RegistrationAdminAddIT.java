package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.yunhefc.common.time.ShanghaiTime;

class RegistrationAdminAddIT extends IntegrationTestSupport {

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdMatchIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long matchId : createdMatchIds) {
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
    void adminAddsFormalPlayerAndAuditsWithoutNotification() throws Exception {
        Cookie admin = bAdminLogin("13900002201");
        playerLogin("13900002202", "补录正式");
        Long matchId = createMatch(admin, "M04补录正式", "2099-09-01T20:00:00");
        setCapacities(matchId, 2, 1, 1);
        Long targetPlayerId = playerId("13900002202");

        MvcResult result = add(admin, matchId, targetPlayerId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.registration.playerId").value(targetPlayerId))
                .andExpect(jsonPath("$.data.registration.type").value(1))
                .andExpect(jsonPath("$.data.registration.typeLabel").value("PLAYER"))
                .andExpect(jsonPath("$.data.registration.status").value(0))
                .andExpect(jsonPath("$.data.registration.statusLabel").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.registration.active").value(true))
                .andReturn();

        Long registrationId = JsonPath.<Number>read(
                result.getResponse().getContentAsString(), "$.data.registration.id").longValue();
        assertThat(statusOf(matchId, "13900002202")).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, registrationId)).isEqualTo("REGISTRATION_ADD");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType')) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, registrationId)).isEqualTo("REGISTRATION");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, registrationId))
                .contains("\"playerId\":" + targetPlayerId)
                .contains("\"status\":0");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'REGISTRATION_CONFIRMED' AND aggregate_id = ?
                """, Integer.class, matchId)).isZero();
    }

    @Test
    void addUsesFormalPoolAndRejectsWhenBothAreFull() throws Exception {
        Cookie admin = bAdminLogin("13900002203");
        Long matchId = createMatch(admin, "M04补录分池", "2099-09-02T20:00:00");
        setCapacities(matchId, 1, 1, 2);

        Cookie confirmed = playerLogin("13900002204", "分池确认");
        Cookie waitlisted = playerLogin("13900002205", "分池候补");
        playerLogin("13900002206", "补录候补");
        playerLogin("13900002207", "补录拒绝");

        signup(confirmed, matchId).andExpect(status().isOk());
        signup(waitlisted, matchId).andExpect(jsonPath("$.data.registration.status").value(1));

        add(admin, matchId, playerId("13900002206"), UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registration.status").value(1))
                .andExpect(jsonPath("$.data.registration.statusLabel").value("WAITLISTED"));
        add(admin, matchId, playerId("13900002207"), UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40903));

        assertThat(countStatus(matchId, 0)).isEqualTo(1);
        assertThat(countStatus(matchId, 1)).isEqualTo(2);
    }

    @Test
    void addAllowedForOpenClosedAndLockedRegardlessOfDeadline() throws Exception {
        Cookie admin = bAdminLogin("13900002208");
        playerLogin("13900002209", "状态补录");

        Long open = createMatch(admin, "M04补录报名中", "2099-09-03T20:00:00");
        jdbc.update("UPDATE team_match SET signup_deadline = '2020-01-01 00:00:00' WHERE id = ?", open);
        add(admin, open, playerId("13900002209"), UUID.randomUUID().toString())
                .andExpect(status().isOk());

        for (int matchStatus : List.of(1, 2)) {
            Long matchId = createMatch(admin, "M04补录状态" + matchStatus, "2099-09-04T20:00:00");
            jdbc.update("UPDATE team_match SET status = ? WHERE id = ?", matchStatus, matchId);
            add(admin, matchId, playerId("13900002209"), UUID.randomUUID().toString())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.registration.status").value(0));
        }

        for (int matchStatus : List.of(3, 4, 5, 6)) {
            Long matchId = createMatch(admin, "M04拒绝状态" + matchStatus, "2099-09-05T20:00:00");
            jdbc.update("UPDATE team_match SET status = ? WHERE id = ?", matchStatus, matchId);
            add(admin, matchId, playerId("13900002209"), UUID.randomUUID().toString())
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(40905));
        }
    }

    @Test
    void addValidatesEligibilityAndDuplicate() throws Exception {
        Cookie admin = bAdminLogin("13900002210");
        guestLogin("13900002211", "补录外挂");
        playerLogin("13900002212", "补录重复");
        Long matchId = createMatch(admin, "M04补录资格", "2099-09-06T20:00:00");
        setCapacities(matchId, 3, 1, 1);

        Long disabledUserId = insertUser("13900002213", 0, roleId("PLAYER"));
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, type, position, skill)
                VALUES (1, ?, '停用账号', 1, 1, 3)
                """, disabledUserId);

        Long otherTeamUserId = insertUser("13900002214", 1, roleId("PLAYER"));
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, type, position, skill)
                VALUES (2, ?, '跨队球员', 1, 1, 3)
                """, otherTeamUserId);

        add(admin, matchId, playerId("13900002211"), UUID.randomUUID().toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        add(admin, matchId, 999999999L, UUID.randomUUID().toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        add(admin, matchId, playerId("13900002213"), UUID.randomUUID().toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        add(admin, matchId, playerId("13900002214"), UUID.randomUUID().toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        Long formalPlayerId = playerId("13900002212");
        add(admin, matchId, formalPlayerId, UUID.randomUUID().toString())
                .andExpect(status().isOk());
        add(admin, matchId, formalPlayerId, UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        jdbc.update("UPDATE registration SET status = 2, cancelled_at = NOW(3) WHERE match_id = ?",
                matchId);
        add(admin, matchId, formalPlayerId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registration.status").value(0));
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM registration WHERE match_id = ?", Integer.class, matchId))
                .isEqualTo(2);
        assertThat(countStatus(matchId, 0)).isEqualTo(1);
    }

    @Test
    void addEnforcesPermissionAndIdempotency() throws Exception {
        Cookie admin = bAdminLogin("13900002215");
        playerLogin("13900002216", "补录幂等");
        Long matchId = createMatch(admin, "M04补录幂等", "2099-09-07T20:00:00");
        Long targetPlayerId = playerId("13900002216");

        Long viewerRole = insertRole("M04_ADD_VIEWER", "attendance:view:any");
        Cookie viewer = insertBAndLogin("13900002217", viewerRole, "Viewer123!");
        add(viewer, matchId, targetPlayerId, UUID.randomUUID().toString())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        mockMvc.perform(post("/api/v1/b/matches/" + matchId + "/registrations")
                        .cookie(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerId\":%d}".formatted(targetPlayerId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        String key = "reg-add-replay";
        add(admin, matchId, targetPlayerId, key)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registration.status").value(0));
        add(admin, matchId, targetPlayerId, key)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.registration.status").value(0));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM registration WHERE match_id = ?", Integer.class, matchId))
                .isEqualTo(1);
        Long registrationId = jdbc.queryForObject(
                "SELECT id FROM registration WHERE match_id = ?", Long.class, matchId);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'REGISTRATION_ADD'
                """, Integer.class, registrationId)).isEqualTo(1);
    }

    @Test
    void addRevivesRegistrationsSoftDeletedByMatchDeleteCascade() throws Exception {
        Cookie admin = bAdminLogin("13900002218");
        playerLogin("13900002219", "补录复活");
        Long matchId = createMatch(admin, "M04补录复活", "2099-09-08T20:00:00");
        Long targetPlayerId = playerId("13900002219");

        add(admin, matchId, targetPlayerId, UUID.randomUUID().toString())
                .andExpect(status().isOk());
        Long registrationId = jdbc.queryForObject(
                "SELECT id FROM registration WHERE match_id = ?", Long.class, matchId);

        // MAT-15 删除比赛会级联伪删除报名；随后恢复比赛行，模拟生产上比赛被恢复后的残留状态。
        deleteMatchAndRestoreRow(admin, matchId);

        add(admin, matchId, targetPlayerId, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.registration.id").value(registrationId))
                .andExpect(jsonPath("$.data.registration.status").value(0));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM registration WHERE match_id = ?", Integer.class, matchId))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT is_deleted FROM registration WHERE id = ?", Integer.class, registrationId))
                .isZero();
    }

    private ResultActions add(Cookie cookie, Long matchId, Long playerId, String idempotencyKey)
            throws Exception {
        return mockMvc.perform(post("/api/v1/b/matches/" + matchId + "/registrations")
                .cookie(cookie)
                .with(csrf())
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerId\":%d}".formatted(playerId)));
    }

    private ResultActions signup(Cookie cookie, Long matchId) throws Exception {
        return mockMvc.perform(post("/api/v1/c/matches/" + matchId + "/registrations")
                .cookie(cookie)
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString()));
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

    private Cookie guestLogin(String phone, String name) throws Exception {
        insertPlayer(phone, name, 0, roleId("GUEST"));
        return cLogin(phone, "Guest123!");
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
