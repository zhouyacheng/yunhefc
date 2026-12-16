package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.auth.domain.UserStatus;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;

class AccountReactivationIT extends AccountITSupport {

    @Test
    void selfRegisterReactivatesDisabledAccountAsPendingGuestAndKeepsHistory() throws Exception {
        String phone = "13900000601";
        Long customRole = insertCustomRole("REACT_CUSTOM_601");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_601");
        String oldPasswordHash = jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId());
        Object createdAt = jdbc.queryForObject(
                "SELECT created_at FROM app_user WHERE id = ?", Object.class, archive.userId());
        Object playerCreatedAt = jdbc.queryForObject(
                "SELECT created_at FROM player WHERE id = ?", Object.class, archive.playerId());

        Cookie admin = bAdminLogin("13900000699");
        Long adminId = userId("13900000699");
        Long matchId = insertMatch();
        insertCancelledRegistration(matchId, archive.playerId());
        insertAttendance(matchId, archive.playerId(), archive.userId());
        insertMatchEvent(matchId, archive.playerId(), archive.userId());
        insertStatsSummary(archive.playerId());
        insertFixedGroupMember(archive.playerId());
        Long activityId = insertActivity();
        insertCancelledActivitySignup(activityId, archive.playerId());
        Long voteId = insertVoteWithSelection(adminId, archive.userId());
        insertContentPost(archive.userId());
        jdbc.update("""
                INSERT INTO notification (user_id, type, title, body, read_at)
                VALUES (?, 10, '审核通过', '历史通知', NOW(3))
                """, archive.userId());

        mockMvc.perform(get("/api/v1/b/votes/" + voteId + "/ballots").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].userName").value("已注销"));

        sendSms(phone, "REGISTER");
        register(phone, "自助复位", 3, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.user.id").value(archive.userId()))
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.statusLabel").value("PENDING"))
                .andExpect(jsonPath("$.data.user.roles.length()").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.user.wechatBound").value(false))
                .andExpect(jsonPath("$.data.player.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.player.name").value("自助复位"))
                .andExpect(jsonPath("$.data.player.type").value(0))
                .andExpect(jsonPath("$.data.player.position").value(3))
                .andExpect(jsonPath("$.data.player.jersey").value(nullValue()))
                .andExpect(jsonPath("$.data.player.skill").value(3.00))
                .andExpect(jsonPath("$.data.player.remark").value(nullValue()))
                .andExpect(jsonPath("$.data.player.avatarUrl").value(nullValue()));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isZero();
        assertThat(jdbc.queryForObject("SELECT mp_openid FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNull();
        assertThat(jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNotEqualTo(oldPasswordHash);
        assertThat(passwordEncoder.matches("Passw0rd!", jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId())))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT created_at FROM app_user WHERE id = ?",
                Object.class, archive.userId())).isEqualTo(createdAt);
        assertThat(activeRoleCodes(archive.userId())).containsExactly("GUEST");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_role WHERE user_id = ? AND is_deleted = 1",
                Integer.class, archive.userId())).isGreaterThanOrEqualTo(3);
        assertThat(customRole).isPositive();
        assertResetProfile(archive.playerId(), "自助复位", 0, 3);
        assertThat(jdbc.queryForObject("SELECT created_at FROM player WHERE id = ?",
                Object.class, archive.playerId())).isEqualTo(playerCreatedAt);

        assertThat(jdbc.queryForObject(
                "SELECT status FROM registration WHERE match_id = ? AND player_id = ?",
                Integer.class, matchId, archive.playerId())).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT cancelled_by FROM registration WHERE match_id = ? AND player_id = ?",
                Long.class, matchId, archive.playerId())).isEqualTo(archive.userId());
        assertThat(jdbc.queryForObject(
                "SELECT status FROM activity_signup WHERE activity_id = ? AND player_id = ?",
                Integer.class, activityId, archive.playerId())).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM attendance WHERE match_id = ? AND player_id = ?",
                Integer.class, matchId, archive.playerId())).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT player_id FROM match_event WHERE match_id = ?",
                Long.class, matchId)).isEqualTo(archive.playerId());
        assertThat(jdbc.queryForObject(
                "SELECT goals FROM player_stats_summary WHERE player_id = ?",
                Integer.class, archive.playerId())).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT rank_no FROM fixed_group_member WHERE player_id = ?",
                Integer.class, archive.playerId())).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT user_id FROM vote_selection WHERE vote_id = ?",
                Long.class, voteId)).isEqualTo(archive.userId());
        assertThat(jdbc.queryForObject(
                "SELECT author_user_id FROM content_post WHERE content = '历史动态'",
                Long.class)).isEqualTo(archive.userId());
        assertThat(jdbc.queryForObject(
                "SELECT read_at FROM notification WHERE user_id = ?",
                Object.class, archive.userId())).isNotNull();
        mockMvc.perform(get("/api/v1/b/votes/" + voteId + "/ballots").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].userName").value("自助复位"));

        assertThat(auditCount("ACCOUNT_REGISTER", archive.userId())).isEqualTo(1);
        assertThat(auditCount("ACCOUNT_REACTIVATE", archive.userId())).isEqualTo(1);
        Map<String, Object> audit = latestAudit("ACCOUNT_REACTIVATE", archive.userId());
        assertThat(audit.get("target_type")).isEqualTo("USER");
        assertThat((String) audit.get("before_json"))
                .contains("\"status\":2", "\"type\":1", "\"ADMIN\"", "\"PLAYER\"",
                        "\"REACT_CUSTOM_601\"");
        assertThat((String) audit.get("after_json"))
                .contains("\"channel\":\"SELF_REGISTER\"", "\"status\":0", "\"type\":0",
                        "\"role\":\"GUEST\"", "\"roles\":[\"GUEST\"]", "\"clearedRoles\"",
                        "\"ADMIN\"", "\"REACT_CUSTOM_601\"");
        assertNoNonAuditOutbox("USER", archive.userId());
    }

    @Test
    void teamInviteReactivationBecomesActiveFormalPlayer() throws Exception {
        String phone = "13900000602";
        insertCustomRole("REACT_CUSTOM_602");
        Archive archive = insertDisabledArchive(phone, 0, "ADMIN", "GUEST", "REACT_CUSTOM_602");
        Cookie admin = bAdminLogin("13900000699");
        String token = createInvite(admin, 0, null);

        sendSms(phone, "REGISTER");
        register(phone, "入队复位", 2, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(archive.userId()))
                .andExpect(jsonPath("$.data.user.status").value(1))
                .andExpect(jsonPath("$.data.user.statusLabel").value("ACTIVE"))
                .andExpect(jsonPath("$.data.user.roles.length()").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.player.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.player.type").value(1))
                .andExpect(jsonPath("$.data.player.name").value("入队复位"));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT mp_openid FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNull();
        assertThat(passwordEncoder.matches("Passw0rd!", jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId())))
                .isTrue();
        assertThat(activeRoleCodes(archive.userId())).containsExactly("PLAYER");
        assertResetProfile(archive.playerId(), "入队复位", 1, 2);
        assertThat(jdbc.queryForObject(
                "SELECT used_count FROM invite_link WHERE token_hash = SHA2(?, 256)",
                Integer.class, token)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM invite_use iu JOIN invite_link il ON il.id = iu.invite_id "
                        + "WHERE il.token_hash = SHA2(?, 256) AND iu.user_id = ?",
                Integer.class, token, archive.userId())).isEqualTo(1);

        assertThat(auditCount("ACCOUNT_REGISTER", archive.userId())).isEqualTo(1);
        Map<String, Object> audit = latestAudit("ACCOUNT_REACTIVATE", archive.userId());
        assertThat((String) audit.get("before_json"))
                .contains("\"status\":2", "\"type\":0", "\"ADMIN\"", "\"REACT_CUSTOM_602\"");
        assertThat((String) audit.get("after_json"))
                .contains("\"channel\":\"TEAM_INVITE\"", "\"status\":1", "\"type\":1",
                        "\"role\":\"PLAYER\"", "\"roles\":[\"PLAYER\"]");
        assertNoNonAuditOutbox("USER", archive.userId());
    }

    @Test
    void matchInviteReactivationStaysPendingGuest() throws Exception {
        String phone = "13900000603";
        insertCustomRole("REACT_CUSTOM_603");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_603");
        String token = "reactivate-match-invite-603";
        Long matchId = insertMatch();
        jdbc.update("""
                INSERT INTO invite_link (team_id, type, token_hash, match_id, inviter_user_id,
                    expires_at, max_uses, used_count, status)
                VALUES (1, 1, SHA2(?, 256), ?, ?, DATE_ADD(NOW(3), INTERVAL 1 DAY), 1, 0, 0)
                """, token, matchId, archive.userId());

        sendSms(phone, "REGISTER");
        register(phone, "比赛邀请复位", 1, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.player.type").value(0));

        assertThat(activeRoleCodes(archive.userId())).containsExactly("GUEST");
        assertResetProfile(archive.playerId(), "比赛邀请复位", 0, 1);
        Map<String, Object> audit = latestAudit("ACCOUNT_REACTIVATE", archive.userId());
        assertThat((String) audit.get("after_json"))
                .contains("\"channel\":\"MATCH_INVITE\"", "\"status\":0", "\"type\":0",
                        "\"role\":\"GUEST\"");
        assertThat(jdbc.queryForObject(
                "SELECT used_count FROM invite_link WHERE token_hash = SHA2(?, 256)",
                Integer.class, token)).isEqualTo(1);
    }

    @Test
    void miniBindReactivationResetsProfileClearsPasswordAndBindsCurrentWechat() throws Exception {
        String phone = "13900000604";
        insertCustomRole("REACT_CUSTOM_604");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_604");
        assertThat(jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNotNull();

        MiniLoginTicket pending = miniLogin("reactivate-604");
        sendBindSmsCode(phone);
        mockMvc.perform(post("/api/v1/c/auth/mini/bind-phone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bindTicket":"%s","phone":"%s","code":"123456","name":"微信复位","position":3}
                                """.formatted(pending.ticket(), phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(archive.userId()))
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.statusLabel").value("PENDING"))
                .andExpect(jsonPath("$.data.user.wechatBound").value(true))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.player.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.player.type").value(0))
                .andExpect(jsonPath("$.data.player.name").value("微信复位"));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isZero();
        assertThat(jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNull();
        assertThat(jdbc.queryForObject("SELECT mp_openid FROM app_user WHERE id = ?",
                String.class, archive.userId())).isEqualTo("mock-openid-reactivate-604");
        assertThat(activeRoleCodes(archive.userId())).containsExactly("GUEST");
        assertResetProfile(archive.playerId(), "微信复位", 0, 3);

        Map<String, Object> audit = latestAudit("ACCOUNT_REACTIVATE", archive.userId());
        assertThat(audit.get("target_type")).isEqualTo("USER");
        assertThat((String) audit.get("before_json"))
                .contains("\"status\":2", "\"type\":1", "\"ADMIN\"", "\"REACT_CUSTOM_604\"");
        assertThat((String) audit.get("after_json"))
                .contains("\"channel\":\"MINI_BIND\"", "\"status\":0", "\"type\":0",
                        "\"role\":\"GUEST\"");
        assertThat(auditCount("WECHAT_BIND", archive.userId())).isEqualTo(1);
        assertNoNonAuditOutbox("USER", archive.userId());
    }

    @Test
    void adminCreateReactivationOverridesPasswordProfileAndRoles() throws Exception {
        String phone = "13900000605";
        insertCustomRole("REACT_CUSTOM_605");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_605");
        Cookie admin = bAdminLogin("13900000698");
        Long adminId = userId("13900000698");

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"AdminNew1!","type":1,
                                 "name":"管理员复位","jersey":701,"region":"上海","remark":"复位备注",
                                 "position":1,"secondaryPosition":2,"thirdPosition":3,"skill":4.25}
                                """.formatted(phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.userId").value(archive.userId()))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.type").value(1))
                .andExpect(jsonPath("$.data.name").value("管理员复位"))
                .andExpect(jsonPath("$.data.jersey").value(701))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.admin").value(false))
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT mp_openid FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNull();
        assertThat(passwordEncoder.matches("AdminNew1!", jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId())))
                .isTrue();
        assertThat(activeRoleCodes(archive.userId())).containsExactly("PLAYER");
        Map<String, Object> player = jdbc.queryForMap("""
                SELECT name, type, position, jersey, secondary_position, third_position,
                       region, remark, avatar_url, skill
                FROM player WHERE id = ?
                """, archive.playerId());
        assertThat(player.get("name")).isEqualTo("管理员复位");
        assertThat(((Number) player.get("type")).intValue()).isEqualTo(1);
        assertThat(((Number) player.get("position")).intValue()).isEqualTo(1);
        assertThat(((Number) player.get("jersey")).intValue()).isEqualTo(701);
        assertThat(((Number) player.get("secondary_position")).intValue()).isEqualTo(2);
        assertThat(((Number) player.get("third_position")).intValue()).isEqualTo(3);
        assertThat(player.get("region")).isEqualTo("上海");
        assertThat(player.get("remark")).isEqualTo("复位备注");
        assertThat(player.get("avatar_url")).isNull();
        assertThat(player.get("skill").toString()).isEqualTo("4.25");

        assertThat(auditCount("PLAYER_CREATE", archive.playerId())).isEqualTo(1);
        assertThat(auditCount("ACCOUNT_REACTIVATE", archive.userId())).isEqualTo(1);
        Map<String, Object> audit = latestAudit("ACCOUNT_REACTIVATE", archive.userId());
        assertThat(audit.get("target_type")).isEqualTo("USER");
        assertThat(((Number) audit.get("actor_user_id")).longValue()).isEqualTo(adminId);
        assertThat((String) audit.get("before_json"))
                .contains("\"status\":2", "\"type\":1", "\"ADMIN\"", "\"REACT_CUSTOM_605\"");
        assertThat((String) audit.get("after_json"))
                .contains("\"channel\":\"ADMIN_CREATE\"", "\"status\":1", "\"type\":1",
                        "\"role\":\"PLAYER\"");
        assertNoNonAuditOutbox("USER", archive.userId());
        assertNoNonAuditOutbox("PLAYER", archive.playerId());
    }

    @Test
    void adminCreateReactivationAsGuestGrantsGuestRole() throws Exception {
        String phone = "13900000606";
        insertCustomRole("REACT_CUSTOM_606");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_606");
        Cookie admin = bAdminLogin("13900000697");

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"AdminNew2!","type":0,
                                 "name":"管理员外挂复位","position":2}
                                """.formatted(phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.type").value(0))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.jersey").value(nullValue()))
                .andExpect(jsonPath("$.data.skill").value(3.00));

        assertThat(activeRoleCodes(archive.userId())).containsExactly("GUEST");
        assertResetProfile(archive.playerId(), "管理员外挂复位", 0, 2);
        assertThat(jdbc.queryForObject("SELECT mp_openid FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNull();
        assertThat(passwordEncoder.matches("AdminNew2!", jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId())))
                .isTrue();
        Map<String, Object> audit = latestAudit("ACCOUNT_REACTIVATE", archive.userId());
        assertThat((String) audit.get("after_json"))
                .contains("\"channel\":\"ADMIN_CREATE\"", "\"status\":1", "\"type\":0",
                        "\"role\":\"GUEST\"");
    }

    @Test
    void adminCreateReactivationRejectsDuplicateFormalJerseyAndRollsBack() throws Exception {
        String phone = "13900000607";
        insertCustomRole("REACT_CUSTOM_607");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_607");
        createPlayerUser("13900000671", "占号球员", 705, 1);
        Cookie admin = bAdminLogin("13900000696");

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"AdminNew3!","type":1,
                                 "name":"号码冲突复位","jersey":705,"position":1}
                                """.formatted(phone)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40904));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isEqualTo(2);
        assertThat(activeRoleCodes(archive.userId()))
                .containsExactlyInAnyOrder("ADMIN", "PLAYER", "REACT_CUSTOM_607");
        assertThat(jdbc.queryForObject(
                "SELECT name FROM player WHERE id = ?", String.class, archive.playerId()))
                .isEqualTo("旧档案");
        assertThat(jdbc.queryForObject(
                "SELECT jersey FROM player WHERE id = ?", Integer.class, archive.playerId()))
                .isEqualTo(706);
        assertThat(auditCount("ACCOUNT_REACTIVATE", archive.userId())).isZero();
        assertThat(auditCount("PLAYER_CREATE", archive.playerId())).isZero();
    }

    @Test
    void pendingOrActivePhoneStillConflicts() throws Exception {
        String activePhone = "13900000608";
        createPlayerUser(activePhone, "正常账号", 708, 1);
        String pendingPhone = "13900000609";
        insertUser(pendingPhone, "GUEST");
        insertPlayer(userId(pendingPhone), "待审核账号", 0, 0);

        sendSms(activePhone, "REGISTER");
        register(activePhone, "重复注册", 2, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));

        sendSms(pendingPhone, "REGISTER");
        register(pendingPhone, "重复注册", 2, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));

        Cookie admin = bAdminLogin("13900000695");
        for (String phone : List.of(activePhone, pendingPhone)) {
            mockMvc.perform(post("/api/v1/b/players")
                            .cookie(admin)
                            .with(csrf())
                            .header("Idempotency-Key", idemKey())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"phone":"%s","password":"Passw0rd!","type":1,
                                     "name":"重复新增","jersey":709,"position":1}
                                    """.formatted(phone)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(40907));
        }
    }

    @Test
    void selfRegisterReactivationRevokesOldSessionsAndNewSessionWorks() throws Exception {
        String phone = "13900000611";
        OldSessions old = disabledArchiveWithSessions(phone);
        Long userId = old.userId();

        sendSms(phone, "REGISTER");
        MvcResult registered = register(phone, "自助复活会话", 3, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId))
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andReturn();
        Cookie newC = cookie(registered, "YHFC_C");

        assertOldSessionsRejected(old);
        mockMvc.perform(get("/api/v1/c/me").cookie(newC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId))
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.roles.length()").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.permissions", hasItem("registration:create:own")))
                .andExpect(jsonPath("$.data.permissions", not(hasItem("audit:view:any"))));

        Cookie reloginC = cLoginWithPassword(phone, "Passw0rd!");
        mockMvc.perform(get("/api/v1/c/me").cookie(reloginC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"));
    }

    @Test
    void teamInviteReactivationRevokesOldSessionsAndGrantsPlayerPermissions() throws Exception {
        String phone = "13900000612";
        OldSessions old = disabledArchiveWithSessions(phone);
        Long userId = old.userId();
        Cookie admin = bAdminLogin("13900000691");
        String token = createInvite(admin, 0, null);

        sendSms(phone, "REGISTER");
        MvcResult registered = register(phone, "入队复活会话", 2, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId))
                .andExpect(jsonPath("$.data.user.status").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"))
                .andReturn();
        Cookie newC = cookie(registered, "YHFC_C");

        assertOldSessionsRejected(old);
        mockMvc.perform(get("/api/v1/c/me").cookie(newC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value(1))
                .andExpect(jsonPath("$.data.user.roles.length()").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.permissions", hasItem("event:edit:any")))
                .andExpect(jsonPath("$.data.permissions", not(hasItem("audit:view:any"))));

        Cookie newB = bLoginWithPassword(phone, "Passw0rd!");
        mockMvc.perform(get("/api/v1/b/me").cookie(newB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.permissions", hasItem("attendance:view:any")))
                .andExpect(jsonPath("$.data.permissions", not(hasItem("audit:view:any"))))
                .andExpect(jsonPath("$.data.sections", not(hasItem("audit"))));
        mockMvc.perform(get("/api/v1/b/me").cookie(admin)).andExpect(status().isOk());
    }

    @Test
    void matchInviteReactivationRevokesOldSessionsAndNewSessionWorks() throws Exception {
        String phone = "13900000613";
        OldSessions old = disabledArchiveWithSessions(phone);
        Long userId = old.userId();
        String token = "reactivate-session-match-613";
        Long matchId = insertMatch();
        jdbc.update("""
                INSERT INTO invite_link (team_id, type, token_hash, match_id, inviter_user_id,
                    expires_at, max_uses, used_count, status)
                VALUES (1, 1, SHA2(?, 256), ?, ?, DATE_ADD(NOW(3), INTERVAL 1 DAY), 1, 0, 0)
                """, token, matchId, userId);

        sendSms(phone, "REGISTER");
        MvcResult registered = register(phone, "比赛邀请复活会话", 1, token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId))
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andReturn();
        Cookie newC = cookie(registered, "YHFC_C");

        assertOldSessionsRejected(old);
        mockMvc.perform(get("/api/v1/c/me").cookie(newC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.roles.length()").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.permissions", hasItem("registration:create:own")))
                .andExpect(jsonPath("$.data.permissions", not(hasItem("event:edit:any"))));
    }

    @Test
    void miniBindReactivationRevokesOldSessionsAndNewSessionWorks() throws Exception {
        String phone = "13900000614";
        OldSessions old = disabledArchiveWithSessions(phone);
        Long userId = old.userId();

        MiniLoginTicket pending = miniLogin("reactivate-session-614");
        sendSms(phone, "BIND");
        MvcResult bound = mockMvc.perform(post("/api/v1/c/auth/mini/bind-phone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bindTicket":"%s","phone":"%s","code":"123456","name":"微信复活会话","position":3}
                                """.formatted(pending.ticket(), phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId))
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.wechatBound").value(true))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"))
                .andReturn();
        Cookie newC = cookie(bound, "YHFC_C");

        assertOldSessionsRejected(old);
        mockMvc.perform(get("/api/v1/c/me").cookie(newC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId))
                .andExpect(jsonPath("$.data.user.status").value(0))
                .andExpect(jsonPath("$.data.user.wechatBound").value(true))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("GUEST"));
    }

    @Test
    void adminCreateReactivationRevokesOldSessionsAndReloginWorks() throws Exception {
        String phone = "13900000615";
        OldSessions old = disabledArchiveWithSessions(phone);
        Long userId = old.userId();
        Cookie admin = bAdminLogin("13900000692");

        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"AdminNew1!","type":1,
                                 "name":"管理员复活会话","jersey":715,"position":1}
                                """.formatted(phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(userId));

        assertOldSessionsRejected(old);
        mockMvc.perform(get("/api/v1/b/me").cookie(admin)).andExpect(status().isOk());

        Cookie newC = cLoginWithPassword(phone, "AdminNew1!");
        mockMvc.perform(get("/api/v1/c/me").cookie(newC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(userId))
                .andExpect(jsonPath("$.data.user.status").value(1))
                .andExpect(jsonPath("$.data.user.roles.length()").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.permissions", hasItem("event:edit:any")))
                .andExpect(jsonPath("$.data.permissions", not(hasItem("audit:view:any"))));

        Cookie newB = bLoginWithPassword(phone, "AdminNew1!");
        mockMvc.perform(get("/api/v1/b/me").cookie(newB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.sections", not(hasItem("audit"))));
    }

    @Test
    void ordinaryRegistrationBindingAndAdminCreateDoNotRevokeExistingSessions() throws Exception {
        String activePhone = "13900000616";
        Archive active = insertActiveArchive(activePhone, "ADMIN", "PLAYER");
        Cookie oldC = cLogin(activePhone, "Admin123!");
        Cookie oldB = bLoginExisting(activePhone);

        String newPhone = "13900000621";
        sendSms(newPhone, "REGISTER");
        register(newPhone, "正常注册", 2, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value(0));

        String bindPhone = "13900000618";
        Long bindUserId = insertUser(bindPhone, "GUEST");
        insertPlayer(bindUserId, "正常绑定", 718, 0);
        Cookie bindC = cLogin(bindPhone, "Admin123!");
        MiniLoginTicket pending = miniLogin("normal-bind-618");
        sendSms(bindPhone, "BIND");
        mockMvc.perform(post("/api/v1/c/auth/mini/bind-phone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bindTicket":"%s","phone":"%s","code":"123456"}
                                """.formatted(pending.ticket(), bindPhone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.wechatBound").value(true));

        Cookie admin = bAdminLogin("13900000693");
        String createdPhone = "13900000622";
        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"Passw0rd!","type":1,
                                 "name":"正常新增","jersey":722,"position":1}
                                """.formatted(createdPhone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1));
        assertThat(redisTemplate.hasKey(
                "yunhefc:auth:session-epoch:" + userId(createdPhone))).isFalse();

        mockMvc.perform(get("/api/v1/c/me").cookie(oldC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(active.userId()));
        mockMvc.perform(get("/api/v1/b/me").cookie(oldB)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/me").cookie(bindC)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(admin)).andExpect(status().isOk());
    }

    @Test
    void failedReactivationAndPhoneConflictsDoNotRevokeExistingSessions() throws Exception {
        String activePhone = "13900000617";
        Archive active = insertActiveArchive(activePhone, "ADMIN", "PLAYER");
        Cookie activeC = cLogin(activePhone, "Admin123!");
        Cookie activeB = bLoginExisting(activePhone);
        String pendingPhone = "13900000623";
        jdbc.update("INSERT INTO app_user (phone, password_hash, status) VALUES (?, ?, 0)",
                pendingPhone, passwordEncoder.encode("Admin123!"));
        Long pendingUserId = userId(pendingPhone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                pendingUserId, roleId("GUEST"));
        insertPlayer(pendingUserId, "待审核会话", 717, 0);
        Cookie pendingC = cLogin(pendingPhone, "Admin123!");

        sendSms(activePhone, "REGISTER");
        register(activePhone, "重复注册", 2, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));
        sendSms(pendingPhone, "REGISTER");
        register(pendingPhone, "待审核重复注册", 2, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));

        Cookie admin = bAdminLogin("13900000694");
        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"Passw0rd!","type":1,
                                 "name":"重复新增","jersey":716,"position":1}
                                """.formatted(activePhone)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40907));

        String failedPhone = "13900000619";
        Archive failed = insertDisabledArchive(failedPhone, 0, "ADMIN", "PLAYER");
        createPlayerUser("13900000672", "占号会话球员", 720, 1);
        mockMvc.perform(post("/api/v1/b/players")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"AdminNew4!","type":1,
                                 "name":"号码冲突复活","jersey":720,"position":1}
                                """.formatted(failedPhone)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40904));
        assertThat(redisTemplate.hasKey(
                "yunhefc:auth:session-epoch:" + failed.userId())).isFalse();

        String failedBindPhone = "13900000624";
        Archive failedBind = insertDisabledArchive(failedBindPhone, 0, "ADMIN", "PLAYER");
        MiniLoginTicket ticket = miniLogin("reactivate-fail-624");
        sendSms(failedBindPhone, "BIND");
        mockMvc.perform(post("/api/v1/c/auth/mini/bind-phone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"bindTicket":"%s","phone":"%s","code":"123456"}
                                """.formatted(ticket.ticket(), failedBindPhone)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        assertThat(redisTemplate.hasKey(
                "yunhefc:auth:session-epoch:" + failedBind.userId())).isFalse();

        mockMvc.perform(get("/api/v1/c/me").cookie(activeC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(active.userId()));
        mockMvc.perform(get("/api/v1/b/me").cookie(activeB)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/me").cookie(pendingC)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(admin)).andExpect(status().isOk());
    }

    @Test
    void disabledPeriodKeepsRejectionSemanticsUntilReactivated() throws Exception {
        String phone = "13900000620";
        OldSessions old = disabledArchiveWithSessions(phone);

        assertRejected(old.c(), "/api/v1/c/me");
        assertRejected(old.b(), "/api/v1/b/me");

        mockMvc.perform(post("/api/v1/c/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"Admin123!"}
                                """.formatted(phone)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40104));
        mockMvc.perform(post("/api/v1/b/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"Admin123!"}
                                """.formatted(phone)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40104));
        sendSms(phone, "RESET");
        mockMvc.perform(post("/api/v1/c/auth/password/reset")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","code":"123456","newPassword":"NewPass1!"}
                                """.formatted(phone)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40104));
        sendSms(phone, "REGISTER");
        sendSms(phone, "BIND");
    }

    // ---------------------------------------------------------------- PLR-12 B07 恢复

    @Test
    void restoreDefaultsToOriginalTypeKeepsPasswordAndClearsOmittedFields() throws Exception {
        String phone = "13900000631";
        insertCustomRole("REACT_CUSTOM_631");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_631");
        String oldPasswordHash = jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId());
        Long matchId = insertMatch();
        insertCancelledRegistration(matchId, archive.playerId());
        jdbc.update("""
                INSERT INTO notification (user_id, type, title, body, read_at)
                VALUES (?, 10, '历史通知', '保留', NOW(3))
                """, archive.userId());
        Cookie admin = bAdminLogin("13900000689");
        Long adminId = userId("13900000689");

        mockMvc.perform(restore(admin, archive.playerId(), idemKey(), """
                        {"reason":" 回队恢复 ","name":"恢复默认","position":2}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.userId").value(archive.userId()))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.statusLabel").value("ACTIVE"))
                .andExpect(jsonPath("$.data.type").value(1))
                .andExpect(jsonPath("$.data.typeLabel").value("PLAYER"))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("PLAYER"))
                .andExpect(jsonPath("$.data.admin").value(false))
                .andExpect(jsonPath("$.data.name").value("恢复默认"))
                .andExpect(jsonPath("$.data.position").value(2))
                .andExpect(jsonPath("$.data.jersey").value(nullValue()))
                .andExpect(jsonPath("$.data.region").value(nullValue()))
                .andExpect(jsonPath("$.data.remark").value(nullValue()))
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.skill").value(3.00))
                .andExpect(jsonPath("$.data.phoneMasked").value("139****0631"));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT mp_openid FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNull();
        assertThat(jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?",
                String.class, archive.userId())).isEqualTo(oldPasswordHash);
        assertThat(passwordEncoder.matches("OldPass1!", jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId())))
                .isTrue();
        assertThat(activeRoleCodes(archive.userId())).containsExactly("PLAYER");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_role WHERE user_id = ? AND is_deleted = 1",
                Integer.class, archive.userId())).isGreaterThanOrEqualTo(2);
        assertResetProfile(archive.playerId(), "恢复默认", 1, 2);

        assertThat(jdbc.queryForObject(
                "SELECT status FROM registration WHERE match_id = ? AND player_id = ?",
                Integer.class, matchId, archive.playerId())).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT read_at FROM notification WHERE user_id = ?",
                Object.class, archive.userId())).isNotNull();

        assertThat(auditCount("USER_RESTORE", archive.userId())).isEqualTo(1);
        Map<String, Object> audit = latestAudit("USER_RESTORE", archive.userId());
        assertThat(audit.get("target_type")).isEqualTo("USER");
        assertThat(((Number) audit.get("actor_user_id")).longValue()).isEqualTo(adminId);
        assertThat((String) audit.get("before_json"))
                .contains("\"status\":2", "\"type\":1", "\"ADMIN\"", "\"PLAYER\"",
                        "\"REACT_CUSTOM_631\"");
        assertThat((String) audit.get("after_json"))
                .contains("\"status\":1", "\"type\":1", "\"role\":\"PLAYER\"",
                        "\"roles\":[\"PLAYER\"]", "\"clearedRoles\"", "\"reason\":\"回队恢复\"");
        assertNoNonAuditOutbox("USER", archive.userId());
        assertNoNonAuditOutbox("PLAYER", archive.playerId());
    }

    @Test
    void restoreAllowsTypeChangeAndNewPassword() throws Exception {
        String phone = "13900000632";
        insertCustomRole("REACT_CUSTOM_632");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_632");
        Cookie admin = bAdminLogin("13900000688");

        mockMvc.perform(restore(admin, archive.playerId(), idemKey(), """
                        {"type":0,"password":"NewPass9!","reason":"改任外挂","name":"恢复外挂",
                         "jersey":708,"region":"杭州","remark":"恢复备注",
                         "position":1,"secondaryPosition":2,"thirdPosition":3,"skill":4.75}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.type").value(0))
                .andExpect(jsonPath("$.data.typeLabel").value("GUEST"))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("GUEST"))
                .andExpect(jsonPath("$.data.admin").value(false))
                .andExpect(jsonPath("$.data.name").value("恢复外挂"))
                .andExpect(jsonPath("$.data.jersey").value(708))
                .andExpect(jsonPath("$.data.region").value("杭州"))
                .andExpect(jsonPath("$.data.remark").value("恢复备注"))
                .andExpect(jsonPath("$.data.avatarUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.skill").value(4.75));

        assertThat(activeRoleCodes(archive.userId())).containsExactly("GUEST");
        assertThat(jdbc.queryForObject("SELECT mp_openid FROM app_user WHERE id = ?",
                String.class, archive.userId())).isNull();
        assertThat(passwordEncoder.matches("NewPass9!", jdbc.queryForObject(
                "SELECT password_hash FROM app_user WHERE id = ?", String.class, archive.userId())))
                .isTrue();
        Map<String, Object> player = jdbc.queryForMap("""
                SELECT name, type, position, jersey, secondary_position, third_position,
                       region, remark, avatar_url, skill
                FROM player WHERE id = ?
                """, archive.playerId());
        assertThat(player.get("name")).isEqualTo("恢复外挂");
        assertThat(((Number) player.get("type")).intValue()).isZero();
        assertThat(((Number) player.get("position")).intValue()).isEqualTo(1);
        assertThat(((Number) player.get("jersey")).intValue()).isEqualTo(708);
        assertThat(((Number) player.get("secondary_position")).intValue()).isEqualTo(2);
        assertThat(((Number) player.get("third_position")).intValue()).isEqualTo(3);
        assertThat(player.get("region")).isEqualTo("杭州");
        assertThat(player.get("remark")).isEqualTo("恢复备注");
        assertThat(player.get("avatar_url")).isNull();
        assertThat(player.get("skill").toString()).isEqualTo("4.75");

        Map<String, Object> audit = latestAudit("USER_RESTORE", archive.userId());
        assertThat((String) audit.get("before_json"))
                .contains("\"status\":2", "\"type\":1", "\"ADMIN\"", "\"REACT_CUSTOM_632\"");
        assertThat((String) audit.get("after_json"))
                .contains("\"status\":1", "\"type\":0", "\"role\":\"GUEST\"",
                        "\"reason\":\"改任外挂\"");

        mockMvc.perform(post("/api/v1/c/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"OldPass1!"}
                                """.formatted(phone)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40102));
        Cookie newSession = cLoginWithPassword(phone, "NewPass9!");
        mockMvc.perform(get("/api/v1/c/me").cookie(newSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("GUEST"));
    }

    @Test
    void restoreRejectsNonDisabledAccountsWith42201() throws Exception {
        String activePhone = "13900000633";
        Archive active = insertActiveArchive(activePhone, "ADMIN", "PLAYER");
        Cookie activeC = cLogin(activePhone, "Admin123!");
        String pendingPhone = "13900000634";
        jdbc.update("INSERT INTO app_user (phone, password_hash, status) VALUES (?, ?, 0)",
                pendingPhone, passwordEncoder.encode("Admin123!"));
        Long pendingUserId = userId(pendingPhone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                pendingUserId, roleId("GUEST"));
        Long pendingPlayerId = insertPlayer(pendingUserId, "待审核恢复", 709, 0);
        Cookie admin = bAdminLogin("13900000687");
        String body = """
                {"reason":"非法恢复","name":"非法恢复","position":1}
                """;

        mockMvc.perform(restore(admin, active.playerId(), idemKey(), body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(restore(admin, pendingPlayerId, idemKey(), body))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        assertThat(activeRoleCodes(active.userId()))
                .containsExactlyInAnyOrder("ADMIN", "PLAYER");
        assertThat(jdbc.queryForObject("SELECT name FROM player WHERE id = ?",
                String.class, active.playerId())).isEqualTo("旧档案");
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, pendingUserId)).isZero();
        assertThat(auditCount("USER_RESTORE", active.userId())).isZero();
        assertThat(auditCount("USER_RESTORE", pendingUserId)).isZero();
        mockMvc.perform(get("/api/v1/c/me").cookie(activeC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(active.userId()));
    }

    @Test
    void restoreRejectsDuplicateFormalJerseyAndRollsBack() throws Exception {
        String phone = "13900000635";
        insertCustomRole("REACT_CUSTOM_635");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_635");
        createPlayerUser("13900000636", "占号球员", 705, 1);
        Cookie admin = bAdminLogin("13900000686");

        mockMvc.perform(restore(admin, archive.playerId(), idemKey(), """
                        {"reason":"冲突恢复","name":"号码冲突恢复","jersey":705,"position":1}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40904));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isEqualTo(2);
        assertThat(activeRoleCodes(archive.userId()))
                .containsExactlyInAnyOrder("ADMIN", "PLAYER", "REACT_CUSTOM_635");
        assertThat(jdbc.queryForObject(
                "SELECT name FROM player WHERE id = ?", String.class, archive.playerId()))
                .isEqualTo("旧档案");
        assertThat(jdbc.queryForObject(
                "SELECT jersey FROM player WHERE id = ?", Integer.class, archive.playerId()))
                .isEqualTo(706);
        assertThat(jdbc.queryForObject(
                "SELECT avatar_url FROM player WHERE id = ?", String.class, archive.playerId()))
                .isEqualTo("avatar/1/old.png");
        assertThat(auditCount("USER_RESTORE", archive.userId())).isZero();
        assertThat(redisTemplate.hasKey(
                "yunhefc:auth:session-epoch:" + archive.userId())).isFalse();
    }

    @Test
    void restoreValidatesPermissionIdempotencyKeyReasonAndPassword() throws Exception {
        String phone = "13900000637";
        insertCustomRole("REACT_CUSTOM_637");
        Archive archive = insertDisabledArchive(phone, 1, "ADMIN", "PLAYER", "REACT_CUSTOM_637");
        Cookie admin = bAdminLogin("13900000685");
        String validBody = """
                {"reason":"校验恢复","name":"校验恢复","position":1}
                """;

        Cookie playerBackend = bLogin("13900000638", "PLAYER");
        mockMvc.perform(restore(playerBackend, archive.playerId(), idemKey(), validBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        mockMvc.perform(post("/api/v1/b/players/" + archive.playerId() + "/restore")
                        .cookie(admin)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(restore(admin, archive.playerId(), idemKey(), """
                        {"reason":"   ","name":"校验恢复","position":1}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(restore(admin, archive.playerId(), idemKey(), """
                        {"reason":"校验恢复","name":"校验恢复","position":1,"password":"passwordonly"}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(restore(admin, archive.playerId(), idemKey(), """
                        {"reason":"校验恢复","name":"校验恢复","position":1,"type":2}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(restore(admin, archive.playerId(), idemKey(), """
                        {"reason":"校验恢复","name":"校验恢复","position":1,"thirdPosition":2}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id = ?",
                Integer.class, archive.userId())).isEqualTo(2);
        assertThat(activeRoleCodes(archive.userId()))
                .containsExactlyInAnyOrder("ADMIN", "PLAYER", "REACT_CUSTOM_637");
        assertThat(auditCount("USER_RESTORE", archive.userId())).isZero();
    }

    @Test
    void restoreReplaysSameResultWithSameIdempotencyKey() throws Exception {
        String phone = "13900000639";
        Archive archive = insertDisabledArchive(phone, 0, "GUEST");
        Cookie admin = bAdminLogin("13900000684");
        String key = idemKey();
        String body = """
                {"reason":"幂等恢复","name":"幂等恢复","jersey":710,"position":2}
                """;

        mockMvc.perform(restore(admin, archive.playerId(), key, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.type").value(0))
                .andExpect(jsonPath("$.data.roles[0]").value("GUEST"));

        mockMvc.perform(restore(admin, archive.playerId(), key, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(archive.playerId()))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.roles[0]").value("GUEST"));

        assertThat(auditCount("USER_RESTORE", archive.userId())).isEqualTo(1);
        assertThat(jdbc.queryForList(
                "SELECT r.code FROM user_role ur JOIN app_role r ON r.id = ur.role_id "
                        + "WHERE ur.user_id = ? AND ur.is_deleted = 0", String.class,
                archive.userId())).containsExactly("GUEST");
    }

    @Test
    void restoreRevokesOldSessionsAndReloginWorksWithoutAffectingOthers() throws Exception {
        String phone = "13900000640";
        OldSessions old = disabledArchiveWithSessions(phone);
        Long otherUserId = createPlayerUser("13900000641", "其他会话球员", 711, 1);
        Cookie otherC = cLogin("13900000641", "Admin123!");
        Cookie admin = bAdminLogin("13900000683");

        assertOldSessionsRejected(old);

        mockMvc.perform(restore(admin, playerId(phone), idemKey(), """
                        {"reason":"会话恢复","name":"会话恢复","jersey":712,"position":1}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(old.userId()))
                .andExpect(jsonPath("$.data.status").value(1));

        assertOldSessionsRejected(old);
        mockMvc.perform(get("/api/v1/b/me").cookie(admin)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/me").cookie(otherC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(otherUserId));

        Cookie newC = cLoginWithPassword(phone, "Admin123!");
        mockMvc.perform(get("/api/v1/c/me").cookie(newC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(old.userId()))
                .andExpect(jsonPath("$.data.user.status").value(1))
                .andExpect(jsonPath("$.data.user.roles.length()").value(1))
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"));
        Cookie newB = bLoginWithPassword(phone, "Admin123!");
        mockMvc.perform(get("/api/v1/b/me").cookie(newB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.id").value(old.userId()))
                .andExpect(jsonPath("$.data.user.roles[0]").value("PLAYER"));
    }

    private RequestBuilder restore(
            Cookie admin, Long playerId, String idemKey, String body) {
        return post("/api/v1/b/players/" + playerId + "/restore")
                .cookie(admin)
                .with(csrf())
                .header("Idempotency-Key", idemKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private ResultActions register(String phone, String name, int position, String inviteToken)
            throws Exception {
        String invite = inviteToken == null
                ? ""
                : ",\"inviteToken\":\"" + inviteToken + "\"";
        return mockMvc.perform(post("/api/v1/c/auth/register")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"phone":"%s","code":"123456","password":"Passw0rd!","name":"%s","position":%d%s}
                        """.formatted(phone, name, position, invite)));
    }

    private void sendSms(String phone, String purpose) throws Exception {
        mockMvc.perform(post("/api/v1/c/auth/sms-codes")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","purpose":"%s"}
                                """.formatted(phone, purpose)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private String createInvite(Cookie admin, int type, Long matchId) throws Exception {
        String match = matchId == null ? "" : ",\"matchId\":" + matchId;
        MvcResult result = mockMvc.perform(post("/api/v1/b/invites")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":%d,\"expiresInDays\":7%s}".formatted(type, match)))
                .andExpect(status().isOk())
                .andReturn();
        String url = JsonPath.read(result.getResponse().getContentAsString(), "$.data.inviteUrl");
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private Archive insertDisabledArchive(String phone, int oldPlayerType, String... roleCodes) {
        return insertArchive(phone, UserStatus.DISABLED.code(), oldPlayerType, roleCodes);
    }

    private Archive insertActiveArchive(String phone, String... roleCodes) {
        return insertArchive(phone, UserStatus.ACTIVE.code(), 1, roleCodes);
    }

    private OldSessions disabledArchiveWithSessions(String phone) throws Exception {
        Archive archive = insertActiveArchive(phone, "ADMIN", "PLAYER");
        Cookie c = cLogin(phone, "Admin123!");
        Cookie b = bLoginExisting(phone);
        jdbc.update("UPDATE app_user SET status = ? WHERE id = ?",
                UserStatus.DISABLED.code(), archive.userId());
        return new OldSessions(archive.userId(), c, b);
    }

    private Archive insertArchive(String phone, int status, int oldPlayerType, String... roleCodes) {
        jdbc.update("""
                INSERT INTO app_user (phone, password_hash, mp_openid, status)
                VALUES (?, ?, ?, ?)
                """, phone, passwordEncoder.encode("OldPass1!"), "stale-" + phone, status);
        Long userId = userId(phone);
        for (String roleCode : roleCodes) {
            jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                    userId, roleId(roleCode));
        }
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, jersey, type, position,
                    secondary_position, third_position, region, remark, avatar_url, skill)
                VALUES (1, ?, '旧档案', 706, ?, 1, 2, 3, '旧地区', '旧备注', 'avatar/1/old.png', 4.50)
                """, userId, oldPlayerType);
        Long playerId = jdbc.queryForObject(
                "SELECT id FROM player WHERE user_id = ?", Long.class, userId);
        return new Archive(userId, playerId);
    }

    private void assertOldSessionsRejected(OldSessions old) throws Exception {
        assertRejected(old.c(), "/api/v1/c/me");
        assertRejected(old.b(), "/api/v1/b/me");
    }

    private void assertRejected(Cookie cookie, String path) throws Exception {
        mockMvc.perform(get(path).cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    private Cookie cLoginWithPassword(String phone, String password) throws Exception {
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

    private Cookie bLoginWithPassword(String phone, String password) throws Exception {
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

    private Long insertCustomRole(String code) {
        jdbc.update("INSERT INTO app_role (team_id, code, name, is_default) VALUES (1, ?, ?, 0)",
                code, code);
        return roleId(code);
    }

    private Long insertMatch() {
        jdbc.update("""
                INSERT INTO team_match (team_id, title, type, start_at, end_at, signup_deadline,
                    cancel_lock, venue, season, home_team_name, away_team_name, capacity,
                    season_match_no, total_match_no, created_by)
                VALUES (1, '复活历史比赛', 1, ?, ?, ?, ?, '测试球场', '2026',
                    '橙队', '兰队', 30, 9501, 9501, 1)
                """, sqlTime(futureAt(1, 10)), sqlTime(futureAt(1, 12)),
                sqlTime(futureAt(1, 8)), sqlTime(futureAt(1, 9)));
        return jdbc.queryForObject(
                "SELECT id FROM team_match WHERE title = '复活历史比赛'", Long.class);
    }

    private void insertCancelledRegistration(Long matchId, Long playerId) {
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, cancelled_at, cancelled_by)
                VALUES (?, ?, 1, 2, NOW(3), ?)
                """, matchId, playerId, userIdByPlayerId(playerId));
    }

    private Long insertActivity() {
        jdbc.update("""
                INSERT INTO team_activity (team_id, title, type, start_at, signup_deadline,
                    location, created_by)
                VALUES (1, '复活历史活动', 0, ?, ?, '测试地点', 1)
                """, sqlTime(futureAt(2, 10)), sqlTime(futureAt(1, 20)));
        return jdbc.queryForObject(
                "SELECT id FROM team_activity WHERE title = '复活历史活动'", Long.class);
    }

    private static String sqlTime(String isoLocalDateTime) {
        return isoLocalDateTime.replace('T', ' ');
    }

    private void insertAttendance(Long matchId, Long playerId, Long recordedBy) {
        jdbc.update("""
                INSERT INTO attendance (match_id, player_id, status, source, recorded_by)
                VALUES (?, ?, 0, 1, ?)
                """, matchId, playerId, recordedBy);
    }

    private void insertMatchEvent(Long matchId, Long playerId, Long createdBy) {
        jdbc.update("""
                INSERT INTO match_event (match_id, team, type, player_id, minute, half, created_by)
                VALUES (?, 0, 0, ?, 10, 0, ?)
                """, matchId, playerId, createdBy);
    }

    private void insertStatsSummary(Long playerId) {
        jdbc.update("""
                INSERT INTO player_stats_summary (team_id, player_id, season, appearances, goals,
                    assists, internal_appearances, internal_wins, own_goals)
                VALUES (1, ?, '2026', 5, 2, 1, 3, 2, 0)
                """, playerId);
    }

    private void insertFixedGroupMember(Long playerId) {
        jdbc.update("""
                INSERT INTO fixed_group_cycle (team_id, quarter, stats_window_start,
                    stats_window_end, status, seed, roster_fingerprint, generated_at)
                VALUES (1, '2026Q4', '2026-10-01', '2026-12-15', 1, 42, REPEAT('a', 64), NOW(3))
                """);
        Long cycleId = jdbc.queryForObject(
                "SELECT id FROM fixed_group_cycle WHERE team_id = 1 AND quarter = '2026Q4'",
                Long.class);
        jdbc.update("""
                INSERT INTO fixed_group (team_id, cycle_id, group_no, name)
                VALUES (1, ?, 1, '一组')
                """, cycleId);
        Long groupId = jdbc.queryForObject(
                "SELECT id FROM fixed_group WHERE cycle_id = ? AND group_no = 1",
                Long.class, cycleId);
        jdbc.update("""
                INSERT INTO fixed_group_member (team_id, cycle_id, group_id, player_id, rank_no,
                    attendance_present, attendance_total, attendance_rate, star, position)
                VALUES (1, ?, ?, ?, 1, 3, 5, 0.6000, 4.50, 1)
                """, cycleId, groupId, playerId);
    }

    private Long insertVoteWithSelection(Long adminId, Long voterUserId) {
        jdbc.update("""
                INSERT INTO vote (team_id, title, max_choices, deadline_at, status, created_by)
                VALUES (1, '历史投票', 1, DATE_ADD(NOW(3), INTERVAL 1 DAY), 0, ?)
                """, adminId);
        Long voteId = jdbc.queryForObject(
                "SELECT id FROM vote WHERE title = '历史投票'", Long.class);
        jdbc.update("INSERT INTO vote_option (vote_id, label, sort_no) VALUES (?, '选项A', 0)",
                voteId);
        Long optionId = jdbc.queryForObject(
                "SELECT id FROM vote_option WHERE vote_id = ?", Long.class, voteId);
        jdbc.update("INSERT INTO vote_selection (vote_id, option_id, user_id) VALUES (?, ?, ?)",
                voteId, optionId, voterUserId);
        return voteId;
    }

    private void insertContentPost(Long userId) {
        jdbc.update("INSERT INTO content_post (team_id, author_user_id, content) VALUES (1, ?, '历史动态')",
                userId);
    }

    private void insertCancelledActivitySignup(Long activityId, Long playerId) {
        jdbc.update("""
                INSERT INTO activity_signup (activity_id, player_id, status, cancelled_at, cancelled_by)
                VALUES (?, ?, 1, NOW(3), ?)
                """, activityId, playerId, userIdByPlayerId(playerId));
    }

    private Long userIdByPlayerId(Long playerId) {
        return jdbc.queryForObject("SELECT user_id FROM player WHERE id = ?", Long.class, playerId);
    }

    private List<String> activeRoleCodes(Long userId) {
        return jdbc.queryForList("""
                SELECT r.code FROM user_role ur JOIN app_role r ON r.id = ur.role_id
                WHERE ur.user_id = ? AND ur.is_deleted = 0 AND r.is_deleted = 0
                """, String.class, userId);
    }

    private void assertResetProfile(Long playerId, String name, int type, int position) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT name, type, position, jersey, secondary_position, third_position,
                       region, remark, avatar_url, skill
                FROM player WHERE id = ?
                """, playerId);
        assertThat(row.get("name")).isEqualTo(name);
        assertThat(((Number) row.get("type")).intValue()).isEqualTo(type);
        assertThat(((Number) row.get("position")).intValue()).isEqualTo(position);
        assertThat(row.get("jersey")).isNull();
        assertThat(row.get("secondary_position")).isNull();
        assertThat(row.get("third_position")).isNull();
        assertThat(row.get("region")).isNull();
        assertThat(row.get("remark")).isNull();
        assertThat(row.get("avatar_url")).isNull();
        assertThat(row.get("skill").toString()).isEqualTo("3.00");
    }

    private int auditCount(String action, Long targetId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                  AND CAST(JSON_EXTRACT(payload_json, '$.targetId') AS SIGNED) = ?
                """, Integer.class, action, targetId);
    }

    private Map<String, Object> latestAudit(String action, Long targetId) {
        return jdbc.queryForMap("""
                SELECT CAST(JSON_EXTRACT(payload_json, '$.actorUserId') AS SIGNED) AS actor_user_id,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType')) AS target_type,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.beforeJson')) AS before_json,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')) AS after_json
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                  AND CAST(JSON_EXTRACT(payload_json, '$.targetId') AS SIGNED) = ?
                ORDER BY id DESC LIMIT 1
                """, action, targetId);
    }

    private void assertNoNonAuditOutbox(String aggregateType, Long aggregateId) {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE aggregate_type = ? AND aggregate_id = ? AND event_type <> 'AUDIT_RECORDED'
                """, Integer.class, aggregateType, aggregateId)).isZero();
    }

    private record Archive(Long userId, Long playerId) {
    }

    private record OldSessions(Long userId, Cookie c, Cookie b) {
    }
}
