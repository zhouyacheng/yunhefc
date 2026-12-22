package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

/**
 * 分享封面 SHR-01/SHR-02：公开只读 PNG、比例参数、球队隔离、404/400 与待审核放行。
 */
class ShareCoverIT extends AccountITSupport {

    @Test
    void matchCoverServesPublicPngInBothRatios() throws Exception {
        Long matchId = insertMatch(1L, "橙队VS兰队", 0, "聚龙足球场");

        MvcResult fiveByFour = mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string("Cache-Control", "max-age=300, public"))
                .andReturn();
        assertPng(fiveByFour.getResponse().getContentAsByteArray(), 500, 400);

        MvcResult square = mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId)
                        .param("ratio", "1x1"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn();
        assertPng(square.getResponse().getContentAsByteArray(), 500, 500);
    }

    @Test
    void activityCoverServesPublicPngInBothRatios() throws Exception {
        Long activityId = insertActivity(1L, "周末聚餐", 0);

        MvcResult fiveByFour = mockMvc.perform(get("/api/v1/c/activities/{id}/share-cover", activityId)
                        .param("ratio", "5x4"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn();
        assertPng(fiveByFour.getResponse().getContentAsByteArray(), 500, 400);

        MvcResult square = mockMvc.perform(get("/api/v1/c/activities/{id}/share-cover", activityId)
                        .param("ratio", "1x1"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn();
        assertPng(square.getResponse().getContentAsByteArray(), 500, 500);
        assertThat(redisTemplate.hasKey("yunhefc:share-cover:activity:" + activityId + ":1x1")).isTrue();
    }

    @Test
    void renderedCoverIsCachedInRedisUntilExpiry() throws Exception {
        Long matchId = insertMatch(1L, "缓存前标题", 0, "测试场地");
        String key = "yunhefc:share-cover:match:" + matchId + ":5x4";

        byte[] first = mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(redisTemplate.hasKey(key)).isTrue();
        assertThat(redisTemplate.getExpire(key, TimeUnit.SECONDS)).isBetween(250L, 300L);

        // 缓存期内数据变更仍返回已缓存封面（最多延迟 5 分钟）。
        jdbc.update("UPDATE team_match SET title = ? WHERE id = ?", "缓存后标题", matchId);
        byte[] cached = mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(cached).isEqualTo(first);

        // 缓存过期/删除后重新渲染最新数据。
        redisTemplate.delete(key);
        byte[] refreshed = mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(refreshed).isNotEqualTo(first);
    }

    @Test
    void corruptedCachePayloadFallsBackToLiveRenderAndRepairsCache() throws Exception {
        Long matchId = insertMatch(1L, "缓存损坏回退", 0, "测试场地");
        String key = "yunhefc:share-cover:match:" + matchId + ":5x4";
        redisTemplate.opsForValue().set(key, "\"not-base64!!\"");

        byte[] png = mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();

        assertPng(png, 500, 400);
        String rewritten = redisTemplate.opsForValue().get(key);
        assertThat(rewritten).isNotEqualTo("\"not-base64!!\"");
        byte[] cached = java.util.Base64.getDecoder().decode(rewritten.replace("\"", ""));
        assertThat(cached).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');

        // 可解码但非 PNG 的旧载荷同样按未命中重渲染并回写。
        redisTemplate.opsForValue().set(key, "\"\"");
        byte[] repaired = mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertPng(repaired, 500, 400);
        assertThat(redisTemplate.opsForValue().get(key)).isNotEqualTo("\"\"");
    }

    @Test
    void unknownOtherTeamOrDeletedResourcesReturnNotFound() throws Exception {
        Long otherTeamMatch = insertMatch(2L, "他队比赛", 0, "测试场地");
        Long deletedMatch = insertMatch(1L, "伪删除比赛", 0, "测试场地");
        jdbc.update("UPDATE team_match SET is_deleted = 1 WHERE id = ?", deletedMatch);
        Long otherTeamActivity = insertActivity(2L, "他队活动", 0);
        Long deletedActivity = insertActivity(1L, "伪删除活动", 0);
        jdbc.update("UPDATE team_activity SET is_deleted = 1 WHERE id = ?", deletedActivity);

        mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", otherTeamMatch))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", deletedMatch))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", 999999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/c/activities/{id}/share-cover", otherTeamActivity))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/c/activities/{id}/share-cover", deletedActivity))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(get("/api/v1/c/activities/{id}/share-cover", 999999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    void unsupportedRatioReturnsValidationError() throws Exception {
        Long matchId = insertMatch(1L, "比例校验", 0, "测试场地");

        mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId).param("ratio", "4x3"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId).param("ratio", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void pendingAccountMayReadShareCover() throws Exception {
        Long matchId = insertMatch(1L, "待审核可读", 0, "测试场地");
        jdbc.update("INSERT INTO app_user (phone, password_hash, status) VALUES (?, ?, 0)",
                "13900000401", passwordEncoder.encode("Passw0rd!"));
        Cookie pending = cLogin("13900000401", "Passw0rd!");

        mockMvc.perform(get("/api/v1/c/matches/{id}/share-cover", matchId).cookie(pending))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
    }

    private static void assertPng(byte[] bytes, int width, int height) throws Exception {
        assertThat(bytes).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(image).isNotNull();
        assertThat(image.getWidth()).isEqualTo(width);
        assertThat(image.getHeight()).isEqualTo(height);
    }

    private Long insertMatch(long teamId, String title, int status, String venue) {
        LocalDateTime start = LocalDateTime.of(2099, 6, 1, 10, 0);
        jdbc.update("""
                INSERT INTO team_match (team_id, title, type, start_at, end_at, signup_deadline,
                    cancel_lock, venue, season, home_team_name, away_team_name, capacity,
                    season_match_no, total_match_no, status, created_by)
                VALUES (?, ?, 1, ?, ?, ?, ?, ?, '2099', '橙队', '兰队', 30, 9901, 9901, ?, 1)
                """, teamId, title, start, start.plusHours(2),
                start.toLocalDate().atStartOfDay(), start.toLocalDate().atStartOfDay().plusMinutes(1),
                venue, status);
        return jdbc.queryForObject("SELECT id FROM team_match WHERE title = ?", Long.class, title);
    }

    private Long insertActivity(long teamId, String title, int status) {
        Long activityId = ActivityFixtures.insert(jdbc, title,
                "2099-06-02T18:00:00", status, 50, "2099-06-01T20:00:00", teamId);
        jdbc.update("UPDATE team_activity SET location = '队内餐厅', cost_per_person = 50.00 WHERE id = ?",
                activityId);
        return activityId;
    }
}
