package com.yunhefc;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.infra.storage.ImageStore;
import com.yunhefc.infra.storage.InMemoryOssGateway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 赞助域全链路（SPA-01~07，05 §3.20、04 §5.40、需求 §6.19）：
 * 公开分组列表、B 端全量列表、创建/编辑/删除/排序、Logo 上传绑定与替换；
 * 权限矩阵、幂等、审计、伪删除、无通知。
 */
class SponsorIT extends ActivityITSupport {

    private static final String PASSWORD = "Passw0rd!";

    @Autowired
    private InMemoryOssGateway ossGateway;

    @Test
    void publicWallAndAdminLifecycle() throws Exception {
        Cookie admin = bAdmin("13900007001");
        Long adminUserId = userId("13900007001");
        insertPlayer(adminUserId, "赞助管理员", 990, 1);
        String platinumKey = uploadLogo(admin);
        String goldKey = uploadLogo(admin);
        String supportKey = uploadLogo(admin);

        MvcResult platinumCreated = createSponsor(admin, "云河体育", 0, platinumKey, "长期支持球队装备")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tierLabel").value("PLATINUM"))
                .andExpect(jsonPath("$.data.sortOrder").value(0))
                .andExpect(jsonPath("$.data.createdBy").value(adminUserId))
                .andExpect(jsonPath("$.data.createdByName").value("赞助管理员"))
                .andReturn();
        Long platinumId = jsonLong(platinumCreated, "$.data.id");
        Long goldId = jsonLong(createSponsor(admin, "海港建设", 1, goldKey, null)
                .andExpect(status().isOk())
                .andReturn(), "$.data.id");
        Long supportId = jsonLong(createSponsor(admin, "老街咖啡", 2, supportKey, "")
                .andExpect(status().isOk())
                .andReturn(), "$.data.id");

        // 公开墙免登录：只返回非空分组，按 0→2；组内按 sort_order,id；英文 tierLabel。
        mockMvc.perform(get("/api/v1/c/sponsors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups.length()").value(3))
                .andExpect(jsonPath("$.data.groups[0].tier").value(0))
                .andExpect(jsonPath("$.data.groups[0].tierLabel").value("PLATINUM"))
                .andExpect(jsonPath("$.data.groups[0].items[0].id").value(platinumId))
                .andExpect(jsonPath("$.data.groups[0].items[0].description").value("长期支持球队装备"))
                .andExpect(jsonPath("$.data.groups[0].items[0].logoUrl").isNotEmpty())
                .andExpect(jsonPath("$.data.groups[1].tier").value(1))
                .andExpect(jsonPath("$.data.groups[1].items[0].description").value(""))
                .andExpect(jsonPath("$.data.groups[2].tier").value(2));

        // B 端全量平铺。
        mockMvc.perform(get("/api/v1/b/sponsors").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(3))
                .andExpect(jsonPath("$.data.items[0].id").value(platinumId))
                .andExpect(jsonPath("$.data.items[1].id").value(goldId))
                .andExpect(jsonPath("$.data.items[2].id").value(supportId));

        // 编辑：改名、清简介、改等级 → 排到新等级末尾。
        mockMvc.perform(patch("/api/v1/b/sponsors/" + platinumId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"云河体育俱乐部","description":null,"tier":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("云河体育俱乐部"))
                .andExpect(jsonPath("$.data.description").value(""))
                .andExpect(jsonPath("$.data.tier").value(1))
                .andExpect(jsonPath("$.data.sortOrder").value(1));

        // 组内上移：与相邻项交换。
        mockMvc.perform(patch("/api/v1/b/sponsors/" + platinumId + "/move")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direction\":\"up\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sortOrder").value(0));
        mockMvc.perform(get("/api/v1/b/sponsors").cookie(admin))
                .andExpect(jsonPath("$.data.items[0].id").value(platinumId))
                .andExpect(jsonPath("$.data.items[1].id").value(goldId));

        // 边界幂等成功。
        mockMvc.perform(patch("/api/v1/b/sponsors/" + platinumId + "/move")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direction\":\"up\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sortOrder").value(0));

        // 删除：伪删除；公开墙与 B 列表均不再展示；Logo best-effort 删除。
        mockMvc.perform(delete("/api/v1/b/sponsors/" + supportId)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));
        assertThat(ossGateway.exists(supportKey)).isFalse();
        mockMvc.perform(get("/api/v1/c/sponsors"))
                .andExpect(jsonPath("$.data.groups.length()").value(1));
        mockMvc.perform(get("/api/v1/b/sponsors").cookie(admin))
                .andExpect(jsonPath("$.data.items.length()").value(2));

        // 审计留痕，但不发通知（除 AUDIT_RECORDED 外无 Outbox 事件）。
        assertThat(outboxActionCount("SPONSOR_CREATE", platinumId)).isEqualTo(1);
        assertThat(outboxActionCount("SPONSOR_UPDATE", platinumId)).isEqualTo(1);
        assertThat(outboxActionCount("SPONSOR_MOVE", platinumId)).isEqualTo(1);
        assertThat(outboxActionCount("SPONSOR_DELETE", supportId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE aggregate_type = 'SPONSOR' AND event_type <> 'AUDIT_RECORDED'
                """, Integer.class)).isZero();
    }

    @Test
    void permissionsValidationAndIdempotency() throws Exception {
        Cookie admin = bAdmin("13900007011");
        String playerPhone = "13900007012";
        cPlayer(playerPhone, "赞助球员");
        Cookie bPlayer = bLoginExisting(playerPhone);
        String logoKey = uploadLogo(admin);

        mockMvc.perform(get("/api/v1/b/sponsors"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/b/sponsors").cookie(bPlayer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/b/sponsors").cookie(admin))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/c/sponsors"))
                .andExpect(status().isOk());

        // 字段边界。
        createSponsor(admin, "  ", 0, logoKey, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createSponsor(admin, "名".repeat(51), 0, logoKey, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createSponsor(admin, "越界等级", 3, logoKey, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createSponsor(admin, "超长简介", 0, logoKey, "简".repeat(501))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createSponsor(admin, "伪造图键", 0, "sponsor/99999/01SZ3M8TQGVWYH4KNPA6REBD9F.jpg", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 幂等：同键同体重放返回同一结果；同键异体 40906。
        String key = idemKey();
        String body = sponsorJson("幂等赞助商", 0, logoKey, null);
        MvcResult first = mockMvc.perform(post("/api/v1/b/sponsors")
                .cookie(admin).with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk()).andReturn();
        Long id = jsonLong(first, "$.data.id");
        MvcResult replay = mockMvc.perform(post("/api/v1/b/sponsors")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(jsonLong(replay, "$.data.id")).isEqualTo(id);
        mockMvc.perform(post("/api/v1/b/sponsors")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sponsorJson("另一个名字", 0, logoKey, null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));

        // 更新：未知字段 40001；显式 null 名称 40001；简介显式 null 清空。
        mockMvc.perform(patch("/api/v1/b/sponsors/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unknown\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(patch("/api/v1/b/sponsors/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 方向非法 40001；删除不存在 404。
        mockMvc.perform(patch("/api/v1/b/sponsors/" + id + "/move")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direction\":\"left\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(delete("/api/v1/b/sponsors/999999")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    void logoUploadBindingAndReplacement() throws Exception {
        Cookie admin = bAdmin("13900007021");
        Cookie otherAdmin = bAdmin("13900007022");

        MvcResult uploaded = uploadLogoResult(admin);
        String key = JsonPath.read(uploaded.getResponse().getContentAsString(), "$.data.objectKey");
        assertThat(ImageStore.issuedUnder(key, "sponsor")).isTrue();
        assertThat(ossGateway.exists(key)).isTrue();

        MvcResult otherUploaded = uploadLogoResult(otherAdmin);
        String otherKey = JsonPath.read(otherUploaded.getResponse().getContentAsString(), "$.data.objectKey");

        // 非图片 41501；超过 5 MiB 40001。
        mockMvc.perform(multipart("/api/v1/b/sponsors/images")
                        .file(new MockMultipartFile("file", "bad", "image/jpeg",
                                "not an image".getBytes(StandardCharsets.UTF_8)))
                        .cookie(admin).with(csrf()))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(41501));
        mockMvc.perform(multipart("/api/v1/b/sponsors/images")
                        .file(new MockMultipartFile("file", "big", "image/jpeg", jpegOfSize(5_242_881L)))
                        .cookie(admin).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 他人对象键与重复绑定均 40001。
        createSponsor(admin, "他人图键", 0, otherKey, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        Long id = jsonLong(createSponsor(admin, "绑定赞助商", 0, key, null)
                .andExpect(status().isOk())
                .andReturn(), "$.data.id");
        createSponsor(admin, "重复绑定", 1, key, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 换图：旧对象提交后删除，新对象保留。
        String newKey = uploadLogo(admin);
        mockMvc.perform(patch("/api/v1/b/sponsors/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"logoObjectKey\":\"" + newKey + "\"}"))
                .andExpect(status().isOk());
        assertThat(ossGateway.exists(key)).isFalse();
        assertThat(ossGateway.exists(newKey)).isTrue();

        // 删除后新对象 best-effort 删除。
        mockMvc.perform(delete("/api/v1/b/sponsors/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk());
        assertThat(ossGateway.exists(newKey)).isFalse();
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

    private Cookie bAdmin(String phone) throws Exception {
        return bAdminLogin(phone);
    }

    private ResultActions createSponsor(Cookie admin, String name, int tier, String logoKey,
                                        String description) throws Exception {
        return mockMvc.perform(post("/api/v1/b/sponsors")
                .cookie(admin).with(csrf())
                .header("Idempotency-Key", idemKey())
                .contentType(MediaType.APPLICATION_JSON)
                .content(sponsorJson(name, tier, logoKey, description)));
    }

    private String sponsorJson(String name, int tier, String logoKey, String description) {
        return """
                {"name":"%s","tier":%d,"logoObjectKey":"%s","description":%s}
                """.formatted(name, tier, logoKey,
                description == null ? "null" : "\"" + description + "\"");
    }

    private String uploadLogo(Cookie admin) throws Exception {
        MvcResult result = uploadLogoResult(admin);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data.objectKey");
    }

    private MvcResult uploadLogoResult(Cookie admin) throws Exception {
        return mockMvc.perform(multipart("/api/v1/b/sponsors/images")
                        .file(new MockMultipartFile("file", "logo", "image/jpeg",
                                AvatarFixtures.JPEG))
                        .cookie(admin).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signedUrl").isNotEmpty())
                .andReturn();
    }

    private Long jsonLong(MvcResult result, String path) throws Exception {
        return JsonPath.<Number>read(result.getResponse().getContentAsString(), path).longValue();
    }

    private int outboxActionCount(String action, Long sponsorId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                  AND aggregate_id = ?
                """, Integer.class, action, sponsorId);
    }

    private byte[] jpegOfSize(long size) {
        int n = (int) size;
        byte[] bytes = new byte[n];
        System.arraycopy(AvatarFixtures.JPEG, 0, bytes, 0, AvatarFixtures.JPEG.length);
        bytes[n - 2] = (byte) 0xFF;
        bytes[n - 1] = (byte) 0xD9;
        return bytes;
    }
}
