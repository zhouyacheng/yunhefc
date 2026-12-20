package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.common.time.ShanghaiTime;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * B 端历史排行榜导入数据管理（STA-04~07）：CRUD、筛选、权限、校验、幂等、审计与伪删除复活。
 */
class StatsImportAdminIT extends AccountITSupport {

    private static final String SOURCE = "legacy_leaderboard_2024_2026";

    @Test
    void lifecycleFiltersAuditAndRevive() throws Exception {
        Cookie admin = bAdminLogin("13900009001");
        Long adminUserId = userId("13900009001");
        insertPlayer(adminUserId, "管理员甲", 90, 1);
        createPlayerUser("13900009002", "历史球员", 9, 1);
        Long playerId = playerId("13900009002");
        createPlayerUser("13900009003", "乙球员", 10, 1);
        Long otherPlayerId = playerId("13900009003");

        MvcResult created = createImport(admin, playerId, "2026", SOURCE, "15", 42, 54, 27)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.playerId").value(playerId))
                .andExpect(jsonPath("$.data.playerName").value("历史球员"))
                .andExpect(jsonPath("$.data.playerJersey").value(9))
                .andExpect(jsonPath("$.data.season").value("2026"))
                .andExpect(jsonPath("$.data.source").value(SOURCE))
                .andExpect(jsonPath("$.data.legacyPlayerId").value("15"))
                .andExpect(jsonPath("$.data.appearances").value(42))
                .andExpect(jsonPath("$.data.goals").value(54))
                .andExpect(jsonPath("$.data.assists").value(27))
                .andExpect(jsonPath("$.data.importedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.createdBy").value(adminUserId))
                .andExpect(jsonPath("$.data.createdByName").value("管理员甲"))
                .andReturn();
        Long id = jsonLong(created, "$.data.id");

        // 同键重复新增 42201；伪删除后再次新增复用原行。
        createImport(admin, playerId, "2026", SOURCE, "15", 1, 1, 1)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        // 筛选：赛季、来源、球员姓名与旧系统 ID。
        mockMvc.perform(get("/api/v1/b/stats-imports")
                        .cookie(admin)
                        .param("season", "2026")
                        .param("source", SOURCE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(id));
        mockMvc.perform(get("/api/v1/b/stats-imports").cookie(admin).param("keyword", "历史球员"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/b/stats-imports").cookie(admin).param("keyword", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].legacyPlayerId").value("15"));
        mockMvc.perform(get("/api/v1/b/stats-imports").cookie(admin).param("season", "2025"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 更新计数、旧系统 ID 与赛季键。
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"legacyPlayerId":"15,20","appearances":40,"goals":50,"assists":25,"season":"HIST"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.legacyPlayerId").value("15,20"))
                .andExpect(jsonPath("$.data.appearances").value(40))
                .andExpect(jsonPath("$.data.goals").value(50))
                .andExpect(jsonPath("$.data.assists").value(25))
                .andExpect(jsonPath("$.data.season").value("HIST"))
                .andExpect(jsonPath("$.data.createdByName").value("管理员甲"));

        // 键冲突：改到另一球员同赛季同来源时报 42201。
        createImport(admin, otherPlayerId, "HIST", SOURCE, "6", 1, 1, 1)
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerId\":" + otherPlayerId + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));

        // 删除伪删除；再次新增同键复活复用原 id。
        mockMvc.perform(delete("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));
        mockMvc.perform(get("/api/v1/b/stats-imports").cookie(admin).param("keyword", "历史球员"))
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goals\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        MvcResult revived = createImport(admin, playerId, "HIST", SOURCE, "15", 3, 2, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appearances").value(3))
                .andExpect(jsonPath("$.data.goals").value(2))
                .andExpect(jsonPath("$.data.createdBy").value(adminUserId))
                .andExpect(jsonPath("$.data.createdByName").value("管理员甲"))
                .andReturn();
        assertThat(jsonLong(revived, "$.data.id")).isEqualTo(id);

        assertThat(auditCount("STATS_IMPORT_CREATE", id)).isEqualTo(2);
        assertThat(auditCount("STATS_IMPORT_UPDATE", id)).isEqualTo(1);
        assertThat(auditCount("STATS_IMPORT_DELETE", id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE aggregate_type = 'STATS_IMPORT' AND event_type <> 'AUDIT_RECORDED'
                """, Integer.class)).isZero();
    }

    @Test
    void anyActiveSourceContributesToLeaderboard() throws Exception {
        Cookie admin = bAdminLogin("13900009031");
        createPlayerUser("13900009032", "来源球员", 32, 1);
        Long playerId = playerId("13900009032");
        String season = String.valueOf(ShanghaiTime.now().getYear());
        createImport(admin, playerId, season, "custom_source_batch", "32", 2, 5, 1)
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/c/team/leaderboards").param("season", season))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].playerId").value(playerId))
                .andExpect(jsonPath("$.data.items[0].goals").value(5))
                .andExpect(jsonPath("$.data.items[0].assists").value(1));
    }

    @Test
    void updateValidatesPlayerOnlyWhenChanged() throws Exception {
        Cookie admin = bAdminLogin("13900009021");
        createPlayerUser("13900009022", "历史球员丙", 22, 1);
        Long playerId = playerId("13900009022");
        createPlayerUser("13900009023", "历史球员丁", 23, 1);
        Long otherPlayerId = playerId("13900009023");
        MvcResult created = createImport(admin, playerId, "2026", SOURCE, "22", 5, 4, 3)
                .andExpect(status().isOk())
                .andReturn();
        Long id = jsonLong(created, "$.data.id");

        // 球员档案缺失/伪删除后，仅改计数仍可保存（不因未改的 playerId 被拒绝）。
        jdbc.update("UPDATE player SET is_deleted = 1 WHERE id = ?", playerId);
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goals\":6,\"playerId\":" + playerId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goals").value(6))
                .andExpect(jsonPath("$.data.playerId").value(playerId));
        // 变更到本队另一球员仍校验并通过；变更到不存在的球员 40001。
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerId\":" + otherPlayerId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.playerId").value(otherPlayerId));
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerId\":999999}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void permissionsValidationAndIdempotency() throws Exception {
        Cookie admin = bAdminLogin("13900009011");
        createPlayerUser("13900009012", "历史球员", 12, 1);
        Long playerId = playerId("13900009012");
        String playerPhone = "13900009013";
        createPlayerUser(playerPhone, "普通球员", 13, 1);
        Cookie bPlayer = bLoginExisting(playerPhone);

        mockMvc.perform(get("/api/v1/b/stats-imports"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/v1/b/stats-imports").cookie(bPlayer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/b/me").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[?(@ == 'statsimports')]").exists());

        // 字段与边界校验。
        createImport(admin, 999999L, "2026", SOURCE, "1", 1, 1, 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        createImport(admin, playerId, "26", SOURCE, "1", 1, 1, 1)
                .andExpect(status().isBadRequest());
        createImport(admin, playerId, "2026", "bad source", "1", 1, 1, 1)
                .andExpect(status().isBadRequest());
        createImport(admin, playerId, "2026", " " + SOURCE, "1", 1, 1, 1)
                .andExpect(status().isBadRequest());
        createImport(admin, playerId, "2026", SOURCE, " 1 ", 1, 1, 1)
                .andExpect(status().isBadRequest());
        createImport(admin, playerId, "2026", SOURCE, " ", 1, 1, 1)
                .andExpect(status().isBadRequest());
        createImport(admin, playerId, "2026", SOURCE, "1", -1, 0, 0)
                .andExpect(status().isBadRequest());

        MvcResult created = createImport(admin, playerId, "2026", SOURCE, "7", 10, 5, 4)
                .andExpect(status().isOk())
                .andReturn();
        Long id = jsonLong(created, "$.data.id");

        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unknown\":1}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/v1/b/stats-imports/999999")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goals\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(delete("/api/v1/b/stats-imports/999999")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/b/stats-imports").cookie(admin).param("pageSize", "15"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        // 幂等：同键同体重放返回同一行；同键异体 40906。
        String key = idemKey();
        String body = """
                {"playerId":%d,"season":"2025","source":"%s","legacyPlayerId":"8",
                 "appearances":9,"goals":6,"assists":3}
                """.formatted(playerId, SOURCE);
        MvcResult first = mockMvc.perform(post("/api/v1/b/stats-imports")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        MvcResult replay = mockMvc.perform(post("/api/v1/b/stats-imports")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(jsonLong(replay, "$.data.id")).isEqualTo(jsonLong(first, "$.data.id"));
        mockMvc.perform(post("/api/v1/b/stats-imports")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("\"goals\":6", "\"goals\":7")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));
    }

    @Test
    void updateKeepsCreatorAndReviveRecordsCurrentAdmin() throws Exception {
        Cookie adminA = bAdminLogin("13900009041");
        Long adminAId = userId("13900009041");
        insertPlayer(adminAId, "管理员甲", 91, 1);
        Cookie adminB = bAdminLogin("13900009042");
        Long adminBId = userId("13900009042");
        insertPlayer(adminBId, "管理员乙", 92, 1);
        createPlayerUser("13900009043", "历史球员", 43, 1);
        Long playerId = playerId("13900009043");

        MvcResult created = createImport(adminA, playerId, "2026", SOURCE, "41", 3, 2, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdBy").value(adminAId))
                .andExpect(jsonPath("$.data.createdByName").value("管理员甲"))
                .andReturn();
        Long id = jsonLong(created, "$.data.id");

        // STA-06 由另一管理员编辑不改变创建人。
        mockMvc.perform(patch("/api/v1/b/stats-imports/" + id)
                        .cookie(adminB).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"goals\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goals").value(4))
                .andExpect(jsonPath("$.data.createdBy").value(adminAId))
                .andExpect(jsonPath("$.data.createdByName").value("管理员甲"));

        // 删除后由另一管理员同键新增：复活复用原行并记录当前管理员为创建人。
        mockMvc.perform(delete("/api/v1/b/stats-imports/" + id)
                        .cookie(adminA).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk());
        MvcResult revived = createImport(adminB, playerId, "2026", SOURCE, "41", 5, 3, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdBy").value(adminBId))
                .andExpect(jsonPath("$.data.createdByName").value("管理员乙"))
                .andReturn();
        assertThat(jsonLong(revived, "$.data.id")).isEqualTo(id);
    }

    private ResultActions createImport(Cookie admin, Long playerId, String season, String source,
                                       String legacyPlayerId, int appearances, int goals, int assists)
            throws Exception {
        String body = """
                {"playerId":%d,"season":"%s","source":"%s","legacyPlayerId":"%s",
                 "appearances":%d,"goals":%d,"assists":%d}
                """.formatted(playerId, season, source, legacyPlayerId, appearances, goals, assists);
        return mockMvc.perform(post("/api/v1/b/stats-imports")
                .cookie(admin).with(csrf())
                .header("Idempotency-Key", idemKey())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private Long jsonLong(MvcResult result, String path) throws Exception {
        return JsonPath.<Number>read(result.getResponse().getContentAsString(), path).longValue();
    }

    private int auditCount(String action, Long targetId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                  AND aggregate_id = ?
                """, Integer.class, action, targetId);
    }
}
