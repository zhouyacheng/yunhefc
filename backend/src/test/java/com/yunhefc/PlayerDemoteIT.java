package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.auth.domain.UserStatus;
import com.yunhefc.contracts.player.PlayerType;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

class PlayerDemoteIT extends IntegrationTestSupport {

    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long userId : createdUserIds) {
            jdbc.update("DELETE FROM player WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM user_role WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM app_user WHERE id = ?", userId);
        }
    }

    @Test
    void demotingFormalTurnsGuestReleasesJerseyAndKeepsProfileAndCustomRoles() throws Exception {
        Cookie admin = adminLogin("13900001001");
        Long customRole = insertRole("M02_DEMOTE_KEEP_CUSTOM", "player:view:any");
        Long userId = insertUser("13900001011", UserStatus.ACTIVE.code(),
                roleId("PLAYER"), customRole);
        Long playerId = insertPlayer(userId, "M02转外甲", 9, PlayerType.PLAYER.code(), 2);
        jdbc.update("UPDATE player SET region = '上海', remark = '原备注' WHERE id = ?", playerId);

        demote(admin, playerId, "{\"reason\":\"误建为正式\"}", "demote-911")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(playerId))
                .andExpect(jsonPath("$.data.userId").value(userId))
                .andExpect(jsonPath("$.data.name").value("M02转外甲"))
                .andExpect(jsonPath("$.data.jersey").value(9))
                .andExpect(jsonPath("$.data.type").value(0))
                .andExpect(jsonPath("$.data.typeLabel").value("GUEST"))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.statusLabel").value("ACTIVE"));

        assertThat(jdbc.queryForObject("SELECT type FROM player WHERE id = ?", Integer.class, playerId))
                .isEqualTo(PlayerType.GUEST.code());
        assertThat(jdbc.queryForObject("SELECT jersey FROM player WHERE id = ?", Integer.class, playerId))
                .isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT formal_jersey FROM player WHERE id = ?", Integer.class, playerId))
                .isNull();
        assertThat(jdbc.queryForObject("SELECT region FROM player WHERE id = ?", String.class, playerId))
                .isEqualTo("上海");
        assertThat(jdbc.queryForObject("SELECT remark FROM player WHERE id = ?", String.class, playerId))
                .isEqualTo("原备注");
        assertThat(roleCodes(userId)).containsExactlyInAnyOrder("GUEST", "M02_DEMOTE_KEEP_CUSTOM");
        assertThat(roleCodes(userId)).doesNotContain("PLAYER");

        Long otherUserId = insertUser("13900001012", UserStatus.ACTIVE.code(), roleId("PLAYER"));
        Long otherPlayerId = insertPlayer(otherUserId, "M02转外乙", 9, PlayerType.PLAYER.code(), 1);
        assertThat(jdbc.queryForObject("SELECT formal_jersey FROM player WHERE id = ?", Integer.class, otherPlayerId))
                .isEqualTo(9);

        Map<String, Object> audit = latestAudit(playerId);
        assertThat(audit.get("action")).isEqualTo("PLAYER_DEMOTE");
        assertThat(audit.get("target_type")).isEqualTo("PLAYER");
        assertThat((String) audit.get("before_json"))
                .contains("\"type\":1", "\"jersey\":9", "\"PLAYER\"");
        assertThat((String) audit.get("after_json"))
                .contains("\"type\":0", "\"jersey\":9", "\"GUEST\"", "\"M02_DEMOTE_KEEP_CUSTOM\"",
                        "误建为正式")
                .doesNotContain("\"PLAYER\"");

        List<Map<String, Object>> events = roleChangedEvents(userId);
        assertThat(events).hasSize(1);
        String payload = (String) events.get(0).get("payload_json");
        assertThat(JsonPath.<Number>read(payload, "$.userId").longValue()).isEqualTo(userId);
        assertThat(JsonPath.<List<String>>read(payload, "$.roles"))
                .containsExactlyInAnyOrder("GUEST", "M02_DEMOTE_KEEP_CUSTOM");
    }

    @Test
    void demoteRejectsAdminRoleWithoutSideEffects() throws Exception {
        Cookie admin = adminLogin("13900001002");
        Long customRole = insertRole("M02_DEMOTE_ADMIN_CUSTOM", "player:view:any");
        Long userId = insertUser("13900001013", UserStatus.ACTIVE.code(),
                roleId("PLAYER"), roleId("ADMIN"), customRole);
        Long playerId = insertPlayer(userId, "M02转外丙", 3, PlayerType.PLAYER.code(), 2);

        demote(admin, playerId, "{\"reason\":\"测试管理员拒绝\"}", "demote-912")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201))
                .andExpect(jsonPath("$.message").value("请先在 B08 移除管理员角色"));

        assertThat(jdbc.queryForObject("SELECT type FROM player WHERE id = ?", Integer.class, playerId))
                .isEqualTo(PlayerType.PLAYER.code());
        assertThat(roleCodes(userId))
                .containsExactlyInAnyOrder("PLAYER", "ADMIN", "M02_DEMOTE_ADMIN_CUSTOM");
        assertThat(auditCount(playerId)).isZero();
        assertThat(roleChangedEvents(userId)).isEmpty();
    }

    @Test
    void demoteRequiresActiveFormalAccount() throws Exception {
        Cookie admin = adminLogin("13900001003");
        Long disabledUserId = insertUser("13900001014", UserStatus.DISABLED.code(), roleId("PLAYER"));
        Long disabledPlayerId = insertPlayer(disabledUserId, "M02转外丁", 16, PlayerType.PLAYER.code(), 1);

        demote(admin, disabledPlayerId, "{\"reason\":\"测试注销账号\"}", "demote-913")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201))
                .andExpect(jsonPath("$.message").value("仅正常状态的账号可转为外挂"));

        assertThat(jdbc.queryForObject("SELECT type FROM player WHERE id = ?", Integer.class, disabledPlayerId))
                .isEqualTo(PlayerType.PLAYER.code());
        assertThat(roleCodes(disabledUserId)).containsExactly("PLAYER");
        assertThat(auditCount(disabledPlayerId)).isZero();
        assertThat(roleChangedEvents(disabledUserId)).isEmpty();
    }

    @Test
    void demotingGuestIsIdempotentWithoutSideEffects() throws Exception {
        Cookie admin = adminLogin("13900001004");
        Long customRole = insertRole("M02_DEMOTE_GUEST_CUSTOM", "player:view:any");
        Long userId = insertUser("13900001015", UserStatus.ACTIVE.code(), roleId("GUEST"), customRole);
        Long playerId = insertPlayer(userId, "M02转外戊", 21, PlayerType.GUEST.code(), 1);

        demote(admin, playerId, "{\"reason\":\"重复提交\"}", "demote-914")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(playerId))
                .andExpect(jsonPath("$.data.type").value(0));

        demote(admin, playerId, "{\"reason\":\"再次提交\"}", "demote-915")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value(0));

        assertThat(jdbc.queryForObject("SELECT jersey FROM player WHERE id = ?", Integer.class, playerId))
                .isEqualTo(21);
        assertThat(roleCodes(userId)).containsExactlyInAnyOrder("GUEST", "M02_DEMOTE_GUEST_CUSTOM");
        assertThat(auditCount(playerId)).isZero();
        assertThat(roleChangedEvents(userId)).isEmpty();
    }

    @Test
    void demotingPendingGuestIsIdempotentWithoutSideEffects() throws Exception {
        Cookie admin = adminLogin("13900001008");
        Long userId = insertUser("13900001019", UserStatus.PENDING.code(), roleId("GUEST"));
        Long playerId = insertPlayer(userId, "M02转外壬", 22, PlayerType.GUEST.code(), 1);

        demote(admin, playerId, "{\"reason\":\"待审核外挂幂等\"}", "demote-923")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(playerId))
                .andExpect(jsonPath("$.data.type").value(0))
                .andExpect(jsonPath("$.data.status").value(0));

        assertThat(roleCodes(userId)).containsExactly("GUEST");
        assertThat(auditCount(playerId)).isZero();
        assertThat(roleChangedEvents(userId)).isEmpty();
    }

    @Test
    void demoteReplayingSameIdempotencyKeyReturnsFirstResultWithoutDuplicateAudit() throws Exception {
        Cookie admin = adminLogin("13900001009");
        Long userId = insertUser("13900001021", UserStatus.ACTIVE.code(), roleId("PLAYER"));
        Long playerId = insertPlayer(userId, "M02转外癸", 23, PlayerType.PLAYER.code(), 2);

        demote(admin, playerId, "{\"reason\":\"幂等重放\"}", "demote-replay-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value(0));

        demote(admin, playerId, "{\"reason\":\"幂等重放\"}", "demote-replay-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value(0));

        assertThat(auditCount(playerId)).isEqualTo(1);
        assertThat(roleChangedEvents(userId)).hasSize(1);
        assertThat(roleCodes(userId)).containsExactly("GUEST");
    }

    @Test
    void demoteRejectsUnknownAndOtherTeamPlayers() throws Exception {
        Cookie admin = adminLogin("13900001005");
        Long userId = insertUser("13900001016", UserStatus.ACTIVE.code(), roleId("PLAYER"));
        Long otherTeamPlayerId = insertPlayer(userId, "M02转外己", 19, PlayerType.PLAYER.code(), 1);
        jdbc.update("UPDATE player SET team_id = 2 WHERE id = ?", otherTeamPlayerId);

        demote(admin, 999_999_999L, "{\"reason\":\"不存在\"}", "demote-916")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        demote(admin, otherTeamPlayerId, "{\"reason\":\"他队球员\"}", "demote-917")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        assertThat(jdbc.queryForObject("SELECT type FROM player WHERE id = ?", Integer.class, otherTeamPlayerId))
                .isEqualTo(PlayerType.PLAYER.code());
        assertThat(roleCodes(userId)).containsExactly("PLAYER");
    }

    @Test
    void demoteRequiresPermissionIdempotencyKeyAndReason() throws Exception {
        Long viewerRole = insertRole("M02_DEMOTE_VIEWER", "match:view:any");
        insertUser("13900001020", UserStatus.ACTIVE.code(), viewerRole);
        Cookie viewer = login("13900001020", "Viewer123!");
        Cookie admin = adminLogin("13900001006");
        Long userId = insertUser("13900001017", UserStatus.ACTIVE.code(), roleId("PLAYER"));
        Long playerId = insertPlayer(userId, "M02转外庚", 18, PlayerType.PLAYER.code(), 0);

        demote(viewer, playerId, "{\"reason\":\"无权限\"}", "demote-918")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        mockMvc.perform(post("/api/v1/b/players/" + playerId + "/demote")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"未登录\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        mockMvc.perform(post("/api/v1/b/players/" + playerId + "/demote")
                        .cookie(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"缺少幂等键\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        demote(admin, playerId, "{}", "demote-919")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        demote(admin, playerId, "{\"reason\":\"   \"}", "demote-920")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        demote(admin, playerId, "{\"reason\":\"" + "a".repeat(201) + "\"}", "demote-921")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        assertThat(jdbc.queryForObject("SELECT type FROM player WHERE id = ?", Integer.class, playerId))
                .isEqualTo(PlayerType.PLAYER.code());
        assertThat(roleCodes(userId)).containsExactly("PLAYER");
        assertThat(auditCount(playerId)).isZero();
        assertThat(roleChangedEvents(userId)).isEmpty();
    }

    @Test
    void demoteKeepsExistingRegistrationSnapshot() throws Exception {
        Cookie admin = adminLogin("13900001007");
        Long userId = insertUser("13900001018", UserStatus.ACTIVE.code(), roleId("PLAYER"));
        Long playerId = insertPlayer(userId, "M02转外辛", 8, PlayerType.PLAYER.code(), 2);
        long matchId = 9_301L;
        jdbc.update("""
                INSERT INTO team_match (id, team_id, title, type, format, start_at, end_at,
                    signup_deadline, cancel_lock, venue, season, home_team_name, away_team_name,
                    status, capacity, season_match_no, total_match_no, created_by)
                VALUES (?, 1, 'P258转外挂测试比赛', 1, '8人制', '2027-01-09 16:00:00',
                    '2027-01-09 18:00:00', '2027-01-08 20:00:00', '2027-01-08 20:01:00',
                    '测试场地', '2027', '橙队', '兰队', 0, 30, 1, 1, 1)
                """, matchId);
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, 1, 0, NOW())
                """, matchId, playerId);

        demote(admin, playerId, "{\"reason\":\"历史报名保留\"}", "demote-922")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value(0));

        assertThat(jdbc.queryForObject(
                "SELECT type FROM registration WHERE match_id = ? AND player_id = ?",
                Integer.class, matchId, playerId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM registration WHERE match_id = ? AND player_id = ?",
                Integer.class, matchId, playerId)).isZero();
    }

    private ResultActions demote(
            Cookie actor, Long playerId, String body, String idempotencyKey) throws Exception {
        return mockMvc.perform(post("/api/v1/b/players/" + playerId + "/demote")
                .cookie(actor)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header("Idempotency-Key", idempotencyKey));
    }

    private List<String> roleCodes(Long userId) {
        return jdbc.queryForList("""
                SELECT r.code FROM user_role ur
                JOIN app_role r ON r.id = ur.role_id
                WHERE ur.user_id = ? AND ur.is_deleted = 0 AND r.is_deleted = 0
                """, String.class, userId);
    }

    private List<Map<String, Object>> roleChangedEvents(Long userId) {
        return jdbc.queryForList("""
                SELECT event_id, team_id, aggregate_type, aggregate_id, event_type, payload_json
                FROM outbox_event
                WHERE event_type = 'ROLE_CHANGED' AND aggregate_type = 'USER' AND aggregate_id = ?
                """, userId);
    }

    private Map<String, Object> latestAudit(Long playerId) {
        return jdbc.queryForMap("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) AS action,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType')) AS target_type,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.beforeJson')) AS before_json,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')) AS after_json
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                ORDER BY id DESC LIMIT 1
                """, playerId);
    }

    private int auditCount(Long playerId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'PLAYER_DEMOTE'
                """, Integer.class, playerId);
    }

    private Long insertUser(String phone, int status, Long... roleIds) {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, ?)", phone, status);
        Long userId = jdbc.queryForObject("SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
        for (Long roleId : roleIds) {
            jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
        }
        createdUserIds.add(userId);
        return userId;
    }

    private Long insertPlayer(Long userId, String name, Integer jersey, int type, int position) {
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, jersey, type, position, skill)
                VALUES (1, ?, ?, ?, ?, ?, 3)
                """, userId, name, jersey, type, position);
        return jdbc.queryForObject("SELECT id FROM player WHERE user_id = ?", Long.class, userId);
    }

    private Long roleId(String code) {
        return jdbc.queryForObject(
                "SELECT id FROM app_role WHERE team_id = 1 AND code = ?", Long.class, code);
    }

    private Long insertRole(String code, String permissionCode) {
        jdbc.update("INSERT INTO app_role (team_id, code, name, is_default) VALUES (1, ?, ?, 0)", code, code);
        Long roleId = roleId(code);
        jdbc.update("""
                INSERT INTO role_permission (role_id, permission_id)
                SELECT ?, id FROM permission WHERE code = ?
                """, roleId, permissionCode);
        return roleId;
    }

    private Cookie adminLogin(String phone) throws Exception {
        insertUser(phone, UserStatus.ACTIVE.code(), roleId("ADMIN"));
        return login(phone, "Admin123!");
    }

    private Cookie login(String phone, String password) throws Exception {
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
