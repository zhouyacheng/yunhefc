package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

class PlayerCreateIT extends AccountITSupport {

    private final List<String> createdPhones = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (String phone : createdPhones) {
            Long userId = jdbc.query("SELECT id FROM app_user WHERE phone = ?",
                    rs -> rs.next() ? rs.getLong(1) : null, phone);
            if (userId == null) {
                continue;
            }
            jdbc.update("DELETE FROM player WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM user_role WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM idempotency_key WHERE user_id = ?", userId);
            jdbc.update("DELETE FROM app_user WHERE id = ?", userId);
        }
    }

    @Test
    void createsActiveFormalPlayerWithRoleAuditAndPassword() throws Exception {
        Cookie admin = bAdminLogin("13900000501");
        String phone = "13900000510";

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "Passw0rd!", 1, """
                                "name":"新建正式球员","jersey":801,"region":"上海","remark":"队长",
                                "position":1,"secondaryPosition":2,"thirdPosition":3,"skill":4.25
                                """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("新建正式球员"))
                .andExpect(jsonPath("$.data.jersey").value(801))
                .andExpect(jsonPath("$.data.type").value(1))
                .andExpect(jsonPath("$.data.typeLabel").value("PLAYER"))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.statusLabel").value("ACTIVE"))
                .andExpect(jsonPath("$.data.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.position").value(1))
                .andExpect(jsonPath("$.data.secondaryPosition").value(2))
                .andExpect(jsonPath("$.data.thirdPosition").value(3))
                .andExpect(jsonPath("$.data.region").value("上海"))
                .andExpect(jsonPath("$.data.remark").value("队长"))
                .andExpect(jsonPath("$.data.skill").value(4.25))
                .andExpect(jsonPath("$.data.phoneMasked").value("139****0510"))
                .andExpect(jsonPath("$.data.admin").value(false))
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));

        Long userId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, userId)).isEqualTo(1);
        assertThat(passwordEncoder.matches("Passw0rd!",
                jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?",
                        String.class, userId))).isTrue();
        assertThat(jdbc.queryForList(
                "SELECT r.code FROM user_role ur JOIN app_role r ON r.id = ur.role_id "
                        + "WHERE ur.user_id = ? AND ur.is_deleted = 0", String.class, userId))
                .containsExactly("PLAYER");
        Long playerId = jdbc.queryForObject(
                "SELECT id FROM player WHERE user_id = ?", Long.class, userId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_event WHERE event_type = 'AUDIT_RECORDED' "
                        + "AND aggregate_id = ? AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) "
                        + "= 'PLAYER_CREATE'", Integer.class, playerId)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/c/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"Passw0rd!"}
                                """.formatted(phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.player.name").value("新建正式球员"));
    }

    @Test
    void createsActiveGuestWithGuestRole() throws Exception {
        Cookie admin = bAdminLogin("13900000502");
        String phone = "13900000520";

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "Passw0rd!", 0, """
                                "name":"新建外挂球员","position":3
                                """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("新建外挂球员"))
                .andExpect(jsonPath("$.data.type").value(0))
                .andExpect(jsonPath("$.data.typeLabel").value("GUEST"))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.jersey").value(nullValue()))
                .andExpect(jsonPath("$.data.skill").value(3.00));

        Long userId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
        assertThat(jdbc.queryForList(
                "SELECT r.code FROM user_role ur JOIN app_role r ON r.id = ur.role_id "
                        + "WHERE ur.user_id = ? AND ur.is_deleted = 0", String.class, userId))
                .containsExactly("GUEST");
    }

    @Test
    void rejectsDuplicatePhoneAndDuplicateFormalJersey() throws Exception {
        Cookie admin = bAdminLogin("13900000503");
        String phone = "13900000530";
        String otherPhone = "13900000531";

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "Passw0rd!", 1, """
                                "name":"号码占用","jersey":802,"position":1
                                """)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "Passw0rd!", 1, """
                                "name":"重复手机号","jersey":803,"position":1
                                """)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(otherPhone, "Passw0rd!", 1, """
                                "name":"号码冲突","jersey":802,"position":1
                                """)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40904));

        // 外挂号码不参与正式唯一约束：可与正式球员同号
        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("13900000532", "Passw0rd!", 0, """
                                "name":"外挂同号","jersey":802,"position":1
                                """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value(0))
                .andExpect(jsonPath("$.data.jersey").value(802));

        // 建档失败时账号一并回滚，手机号仍可用于再次创建
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE phone = ?",
                Integer.class, otherPhone)).isZero();
    }

    @Test
    void validatesPasswordPositionAndType() throws Exception {
        Cookie admin = bAdminLogin("13900000504");
        String phone = "13900000540";

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "passwordonly", 1, """
                                "name":"密码不合规","position":1
                                """)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "Passw0rd!", 1, """
                                "name":"位置不合规","position":1,"thirdPosition":2
                                """)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "Passw0rd!", 2, """
                                "name":"类型不合规","position":1
                                """)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(phone, "Passw0rd!", 1, """
                                "name":"星级不合规","position":1,"skill":5.25
                                """)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE phone = ?",
                Integer.class, phone)).isZero();
    }

    @Test
    void requiresIdempotencyKeyAndReplaysSameResult() throws Exception {
        Cookie admin = bAdminLogin("13900000505");
        String phone = "13900000550";
        String payload = body(phone, "Passw0rd!", 1, """
                "name":"幂等球员","jersey":804,"position":1
                """);

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        String key = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk());
        Long playerId = jdbc.queryForObject(
                "SELECT p.id FROM player p JOIN app_user u ON u.id = p.user_id WHERE u.phone = ?",
                Long.class, phone);

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(playerId));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM app_user WHERE phone = ?",
                Integer.class, phone)).isEqualTo(1);
    }

    private String body(String phone, String password, int type, String fields) {
        createdPhones.add(phone);
        return """
                {"phone":"%s","password":"%s","type":%d,%s}
                """.formatted(phone, password, type, fields);
    }
}
