package com.yunhefc;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.common.time.ShanghaiTime;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 公共消息全链路（MSC-01~05，05 §3.23、04 §5.46、需求 §6.22）：
 * C 端登录隔离与公告条口径、B 端生命周期、权限矩阵、校验、幂等与审计；不发通知。
 */
class MessageIT extends AccountITSupport {

    private static final String PASSWORD = "Passw0rd!";
    private static final String PUBLIC_CACHE_KEY = "yunhefc:message:public:1";
    private static final String PUBLIC_CACHE_VERSION_KEY = "yunhefc:message:public:version:1";

    @Test
    void cEndpointRequiresLoginAndReturnsPublishedOnly() throws Exception {
        insertMessage("已发布 A", "正文 A", 1, ShanghaiTime.now());
        insertMessage("已发布 B", "正文 B", 1, ShanghaiTime.now().minusMinutes(1));
        insertMessage("草稿", "草稿正文", 0, null);
        insertMessage("已下架", "下架正文", 2, ShanghaiTime.now().minusMinutes(2));

        mockMvc.perform(get("/api/v1/c/messages"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        Cookie player = cPlayer("13900008001", "公告球员");
        Cookie guest = cGuest("13900008002");
        Cookie pending = cPending("13900008003");

        for (Cookie cookie : new Cookie[]{player, guest, pending}) {
            mockMvc.perform(get("/api/v1/c/messages").cookie(cookie))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(2))
                    .andExpect(jsonPath("$.data.items[0].title").value("已发布 A"))
                    .andExpect(jsonPath("$.data.items[1].title").value("已发布 B"));
        }

        // 最多 10 条，按发布时间倒序；直接写库不触发失效，清掉缓存模拟过期后回源。
        for (int i = 0; i < 12; i++) {
            insertMessage("公告 " + i, "正文 " + i, 1, ShanghaiTime.now().plusMinutes(i));
        }
        redisTemplate.delete(PUBLIC_CACHE_KEY);
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(10))
                .andExpect(jsonPath("$.data.items[0].title").value("公告 11"))
                .andExpect(jsonPath("$.data.items[9].title").value("公告 2"));
    }

    @Test
    void adminLifecycleAndAudit() throws Exception {
        Cookie admin = bAdmin("13900008011");
        Long adminUserId = userId("13900008011");
        insertPlayer(adminUserId, "消息管理员", 990, 1);
        Cookie player = cPlayer("13900008012", "公告球员");

        MvcResult created = createMessage(admin, "本周比赛调整", "改到周日 14:00", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.statusLabel").value("DRAFT"))
                .andExpect(jsonPath("$.data.createdBy").value(adminUserId))
                .andExpect(jsonPath("$.data.createdByName").value("消息管理员"))
                .andReturn();
        Long messageId = jsonLong(created, "$.data.id");

        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(0));

        // 发布后 C 端可见。
        mockMvc.perform(patch("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.statusLabel").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.publishedAt").isNotEmpty());
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].title").value("本周比赛调整"));

        // 编辑标题与正文。
        mockMvc.perform(patch("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"本周比赛改到周日\",\"content\":\"请留意报名截止\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("本周比赛改到周日"))
                .andExpect(jsonPath("$.data.content").value("请留意报名截止"));

        // 下架后 C 端消失；再次发布回到公告条。
        mockMvc.perform(patch("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(0));
        mockMvc.perform(patch("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1));

        // B 端列表筛选、关键字与分页。
        mockMvc.perform(get("/api/v1/b/messages")
                        .cookie(admin)
                        .param("status", "1")
                        .param("keyword", "周日"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(messageId));

        // 删除：伪删除，C/B 均不再展示。
        mockMvc.perform(delete("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(0));
        mockMvc.perform(get("/api/v1/b/messages").cookie(admin))
                .andExpect(jsonPath("$.data.items.length()").value(0));

        // 审计 3 类动作，除 AUDIT_RECORDED 外无 Outbox 事件。
        assertThat(outboxActionCount("MESSAGE_CREATE", messageId)).isEqualTo(1);
        assertThat(outboxActionCount("MESSAGE_UPDATE", messageId)).isEqualTo(4);
        assertThat(outboxActionCount("MESSAGE_DELETE", messageId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE aggregate_type = 'MESSAGE' AND event_type <> 'AUDIT_RECORDED'
                """, Integer.class)).isZero();
    }

    @Test
    void publicListIsCachedInRedisForOneDayAndEvictedOnMutations() throws Exception {
        Cookie admin = bAdmin("13900008031");
        Cookie player = cPlayer("13900008032", "缓存球员");

        MvcResult created = createMessage(admin, "缓存公告", "正文", 1)
                .andExpect(status().isOk())
                .andReturn();
        Long firstId = jsonLong(created, "$.data.id");

        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].title").value("缓存公告"));

        String key = PUBLIC_CACHE_KEY;
        assertThat(redisTemplate.hasKey(key)).isTrue();
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        assertThat(ttl).isBetween(Duration.ofHours(23).toSeconds(), Duration.ofDays(1).toSeconds());

        // 绕过应用直接写库不失效缓存：读路径仍命中 Redis。
        insertMessage("绕过缓存", "正文", 1, ShanghaiTime.now().minusMinutes(1));
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].title").value("缓存公告"));

        // 编辑提交后失效缓存，下次读取回源到最新数据。
        String versionKey = PUBLIC_CACHE_VERSION_KEY;
        String versionBeforeEdit = redisTemplate.opsForValue().get(versionKey);
        assertThat(versionBeforeEdit).isNotBlank();
        mockMvc.perform(patch("/api/v1/b/messages/" + firstId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"缓存公告改\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].title").value("缓存公告改"));
        String versionAfterEdit = redisTemplate.opsForValue().get(versionKey);
        assertThat(versionAfterEdit).isNotBlank().isNotEqualTo(versionBeforeEdit);

        // 新增提交后失效缓存。
        createMessage(admin, "缓存公告二", "正文", 1).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(3));

        // 删除提交后失效缓存。
        mockMvc.perform(delete("/api/v1/b/messages/" + firstId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/messages").cookie(player))
                .andExpect(jsonPath("$.data.items.length()").value(2));
    }

    @Test
    void permissionsValidationAndIdempotency() throws Exception {
        Cookie admin = bAdmin("13900008021");
        String playerPhone = "13900008022";
        cPlayer(playerPhone, "公告球员");
        Cookie bPlayer = bLoginExisting(playerPhone);

        mockMvc.perform(get("/api/v1/b/messages"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/b/messages").cookie(bPlayer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/b/messages").cookie(admin))
                .andExpect(status().isOk());

        // 字段与状态边界。
        createMessage(admin, "  ", "正文", 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createMessage(admin, "标".repeat(129), "正文", 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createMessage(admin, "标题", "正".repeat(2001), 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createMessage(admin, "标题", "正文", 2)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        MvcResult created = createMessage(admin, "状态校验", "正文", 0)
                .andExpect(status().isOk())
                .andReturn();
        Long messageId = jsonLong(created, "$.data.id");

        mockMvc.perform(patch("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(patch("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unknown\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(patch("/api/v1/b/messages/" + messageId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":2}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
        mockMvc.perform(patch("/api/v1/b/messages/999999")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"不存在\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(delete("/api/v1/b/messages/999999")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/b/messages").cookie(admin).param("pageSize", "15"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 幂等：同键同体重放返回同一结果；同键异体 40906。
        String key = idemKey();
        String body = """
                {"title":"幂等公告","content":"同一请求","status":1}
                """;
        MvcResult first = mockMvc.perform(post("/api/v1/b/messages")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        Long firstId = jsonLong(first, "$.data.id");
        MvcResult replay = mockMvc.perform(post("/api/v1/b/messages")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(jsonLong(replay, "$.data.id")).isEqualTo(firstId);
        mockMvc.perform(post("/api/v1/b/messages")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"幂等公告","content":"不同请求","status":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));
    }

    // ---------- 夹具 ----------

    private Cookie cPlayer(String phone, String name) throws Exception {
        createPlayerUser(phone, name, Integer.parseInt(phone.substring(phone.length() - 3)), 1);
        return cLogin(phone, PASSWORD);
    }

    private Cookie cGuest(String phone) throws Exception {
        Long userId = insertUser(phone, "GUEST");
        insertPlayer(userId, "外挂用户", 21, 0);
        return cLogin(phone, PASSWORD);
    }

    private Cookie cPending(String phone) throws Exception {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 0)", phone);
        Long userId = userId(phone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                userId, roleId("GUEST"));
        return cLogin(phone, PASSWORD);
    }

    private Cookie bAdmin(String phone) throws Exception {
        return bAdminLogin(phone);
    }

    private Long insertMessage(String title, String content, int status, LocalDateTime publishedAt) {
        jdbc.update("""
                INSERT INTO message (team_id, title, content, status, published_at,
                                     created_by, updated_by)
                VALUES (1, ?, ?, ?, ?, 1001, 1001)
                """, title, content, status, publishedAt);
        return jdbc.queryForObject(
                "SELECT id FROM message WHERE title = ? ORDER BY id DESC LIMIT 1",
                Long.class, title);
    }

    private ResultActions createMessage(Cookie admin, String title, String content, int status)
            throws Exception {
        String body = """
                {"title":"%s","content":"%s","status":%s}
                """.formatted(title, content, status);
        return mockMvc.perform(post("/api/v1/b/messages")
                .cookie(admin).with(csrf())
                .header("Idempotency-Key", idemKey())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Long jsonLong(MvcResult result, String path) throws Exception {
        return JsonPath.<Number>read(result.getResponse().getContentAsString(), path).longValue();
    }

    private int outboxActionCount(String action, Long messageId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                  AND aggregate_id = ?
                """, Integer.class, action, messageId);
    }
}
