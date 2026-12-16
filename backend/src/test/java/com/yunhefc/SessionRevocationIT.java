package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yunhefc.auth.domain.UserStatus;
import com.yunhefc.contracts.security.SessionKeys;
import com.yunhefc.contracts.security.SessionRevocationPort;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SessionRevocationIT extends AccountITSupport {

    @Autowired
    private SessionRevocationPort sessionRevocationPort;

    @Test
    void revokeAllRejectsOldCAndBSessionsAndAllowsRelogin() throws Exception {
        Long userId = createAdminUser("13900000701", "会话失效甲", 10);
        createAdminUser("13900000702", "会话失效乙", 11);
        Cookie oldC = cLogin("13900000701", "Admin123!");
        Cookie oldB = bLoginExisting("13900000701");
        Cookie otherC = cLogin("13900000702", "Admin123!");
        Cookie otherB = bLoginExisting("13900000702");

        mockMvc.perform(get("/api/v1/c/me").cookie(oldC)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(oldB)).andExpect(status().isOk());

        sessionRevocationPort.revokeAll(userId);

        mockMvc.perform(get("/api/v1/c/me").cookie(oldC))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/b/me").cookie(oldB))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/c/me").cookie(otherC)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(otherB)).andExpect(status().isOk());

        Cookie newC = cLogin("13900000701", "Admin123!");
        Cookie newB = bLoginExisting("13900000701");
        assertThat(newC.getValue()).isNotEqualTo(oldC.getValue());
        assertThat(newB.getValue()).isNotEqualTo(oldB.getValue());
        mockMvc.perform(get("/api/v1/c/me").cookie(newC)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(newB)).andExpect(status().isOk());
    }

    @Test
    void revokedSessionStaysRejectedAfterAccountStatusChanges() throws Exception {
        Long userId = createAdminUser("13900000711", "状态变化", 12);
        Cookie oldC = cLogin("13900000711", "Admin123!");
        Cookie oldB = bLoginExisting("13900000711");

        sessionRevocationPort.revokeAll(userId);
        jdbc.update("UPDATE app_user SET status = ? WHERE id = ?", UserStatus.DISABLED.code(), userId);
        jdbc.update("UPDATE app_user SET status = ? WHERE id = ?", UserStatus.ACTIVE.code(), userId);

        mockMvc.perform(get("/api/v1/c/me").cookie(oldC))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/b/me").cookie(oldB))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        mockMvc.perform(get("/api/v1/c/me").cookie(cLogin("13900000711", "Admin123!")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(bLoginExisting("13900000711")))
                .andExpect(status().isOk());
    }

    @Test
    void legacySessionWithoutEpochMarkerIsRejectedAfterRevocation() throws Exception {
        Long userId = createAdminUser("13900000721", "旧会话", 13);
        createAdminUser("13900000722", "旧会话其他", 14);
        Cookie legacyC = cLogin("13900000721", "Admin123!");
        Cookie legacyB = bLoginExisting("13900000721");
        Cookie otherLegacyC = cLogin("13900000722", "Admin123!");
        stripEpochMarker(legacyC);
        stripEpochMarker(legacyB);
        stripEpochMarker(otherLegacyC);

        mockMvc.perform(get("/api/v1/c/me").cookie(legacyC)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(legacyB)).andExpect(status().isOk());
        // 同用户新登录初始化代数键后，未失效的存量会话仍保持可用
        mockMvc.perform(get("/api/v1/c/me").cookie(cLogin("13900000721", "Admin123!")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/me").cookie(legacyC)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(legacyB)).andExpect(status().isOk());

        sessionRevocationPort.revokeAll(userId);

        mockMvc.perform(get("/api/v1/c/me").cookie(legacyC))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/b/me").cookie(legacyB))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/c/me").cookie(otherLegacyC)).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/c/me").cookie(cLogin("13900000721", "Admin123!")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/b/me").cookie(bLoginExisting("13900000721")))
                .andExpect(status().isOk());
    }

    @Test
    void logoutEndsOnlyCurrentSession() throws Exception {
        createAdminUser("13900000731", "登出", 15);
        Cookie cCookie = cLogin("13900000731", "Admin123!");
        Cookie otherCookie = cLogin("13900000731", "Admin123!");
        String token = cCsrfToken(cCookie);
        mockMvc.perform(post("/api/v1/c/auth/logout")
                        .cookie(cCookie)
                        .header("X-XSRF-TOKEN", token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/me").cookie(cCookie)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/c/me").cookie(otherCookie)).andExpect(status().isOk());
    }

    @Test
    void markedSessionRejectedWhenEpochKeyLost() throws Exception {
        Long userId = createAdminUser("13900000751", "代数丢失", 16);
        Cookie cCookie = cLogin("13900000751", "Admin123!");
        mockMvc.perform(get("/api/v1/c/me").cookie(cCookie)).andExpect(status().isOk());

        redisTemplate.delete("yunhefc:auth:session-epoch:" + userId);

        mockMvc.perform(get("/api/v1/c/me").cookie(cCookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/c/me").cookie(cLogin("13900000751", "Admin123!")))
                .andExpect(status().isOk());
    }

    private Long createAdminUser(String phone, String name, int jersey) {
        Long userId = insertUser(phone, "ADMIN");
        insertPlayer(userId, name, jersey, 1);
        return userId;
    }

    /** 模拟上线前已签发、未携带会话代数标记的存量会话。 */
    private void stripEpochMarker(Cookie cookie) {
        String key = "yunhefc:session:sessions:" + cookie.getValue();
        String field = "sessionAttr:" + SessionKeys.SESSION_EPOCH;
        assertThat(redisTemplate.opsForHash().hasKey(key, field))
                .as("session %s stored with epoch marker", key)
                .isTrue();
        redisTemplate.opsForHash().delete(key, field);
    }
}
