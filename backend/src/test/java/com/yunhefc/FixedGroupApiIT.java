package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.fixedgroup.domain.FixedGroupFingerprint;
import com.yunhefc.fixedgroup.domain.FixedGroupNames;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * M20 季度固定小组接口（FGR-01~08，P-191 实施票 05）：可见性、周期列表与详情、
 * 生成/调整/公示/互换状态机、组对历史与权限矩阵。
 */
class FixedGroupApiIT extends AccountITSupport {

    private static final String PASSWORD = "Player123!";
    private static final String QUARTER = "2027Q1";

    @Test
    void currentFollowsFormalPlayerVisibility() throws Exception {
        List<Long> players = players(10);
        seedCycle(QUARTER, 1, List.of(players.subList(0, 4), players.subList(4, 8)),
                players.subList(8, 10));
        Cookie player = cLogin(playerPhone(0), PASSWORD);

        mockMvc.perform(get("/api/v1/c/fixed-groups/current"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/c/fixed-groups/current").cookie(guest("13910007001")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/v1/c/fixed-groups/current").cookie(pending("13910007002")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40303));

        mockMvc.perform(get("/api/v1/c/fixed-groups/current").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quarter").value(QUARTER))
                .andExpect(jsonPath("$.data.publishedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.statsWindow.start").value("2026-10-01"))
                .andExpect(jsonPath("$.data.statsWindow.end").value("2026-12-15"))
                .andExpect(jsonPath("$.data.groups.length()").value(2))
                .andExpect(jsonPath("$.data.groups[0].name").value("一组"))
                .andExpect(jsonPath("$.data.groups[0].members.length()").value(4))
                .andExpect(jsonPath("$.data.groups[0].members[0].rankNo").value(1))
                .andExpect(jsonPath("$.data.groups[0].members[0].attendanceRate").value(1.0))
                .andExpect(jsonPath("$.data.pool.length()").value(2));
    }

    @Test
    void currentReturnsEmptyStructureWhenNothingPublished() throws Exception {
        List<Long> players = players(8);
        seedCycle(QUARTER, 0, List.of(players.subList(0, 4), players.subList(4, 8)), List.of());
        Cookie player = cLogin(playerPhone(0), PASSWORD);

        mockMvc.perform(get("/api/v1/c/fixed-groups/current").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quarter").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.groups.length()").value(0))
                .andExpect(jsonPath("$.data.pool.length()").value(0));
    }

    @Test
    void cyclesSupportFiltersPaginationAndPermissionMatrix() throws Exception {
        List<Long> players = players(8);
        seedCycle("2026Q4", 1, List.of(players.subList(0, 4), players.subList(4, 8)), List.of(),
                "2026-07-01", "2026-09-15");
        seedCycle(QUARTER, 0, List.of(players.subList(0, 4), players.subList(4, 8)), List.of());
        Cookie admin = bLogin("13910007011", "ADMIN");
        Long adminUserId = userId("13910007011");
        insertPlayer(adminUserId, "小组管理员", 991, 1);
        jdbc.update("UPDATE fixed_group_cycle SET generated_by = ? WHERE quarter = ?",
                adminUserId, QUARTER);

        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].quarter").value(QUARTER))
                .andExpect(jsonPath("$.data.items[0].statusLabel").value("DRAFT"))
                .andExpect(jsonPath("$.data.items[0].statsWindow.start").value("2026-10-01"))
                .andExpect(jsonPath("$.data.items[0].statsWindow.end").value("2026-12-15"))
                .andExpect(jsonPath("$.data.items[0].generatedBy").value(adminUserId))
                .andExpect(jsonPath("$.data.items[0].generatedByName").value("小组管理员"))
                .andExpect(jsonPath("$.data.items[1].statusLabel").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.items[1].generatedBy").doesNotExist())
                .andExpect(jsonPath("$.data.items[1].generatedByName").doesNotExist());
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles").param("status", "1").cookie(admin))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].quarter").value("2026Q4"));
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles").param("quarter", QUARTER).cookie(admin))
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles").param("status", "5").cookie(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles").param("pageSize", "5").cookie(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        Long cycleId = jdbc.queryForObject(
                "SELECT id FROM fixed_group_cycle WHERE quarter = ?", Long.class, QUARTER);
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles/" + cycleId).cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.seed").value(42))
                .andExpect(jsonPath("$.data.rosterFingerprint").isNotEmpty())
                .andExpect(jsonPath("$.data.warnings").isArray())
                .andExpect(jsonPath("$.data.groups.length()").value(2));
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles/999999").cookie(admin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        Cookie playerBackend = bLoginExisting(playerPhone(0));
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles").cookie(playerBackend))
                .andExpect(status().isOk());
        generate(playerBackend, "{\"quarter\":\"2027Q2\"}", key())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    void generateAdjustPublishAndSwapDriveTheStateMachine() throws Exception {
        List<Long> players = players(8);
        Cookie admin = bLogin("13910007021", "ADMIN");

        String generateKey = key();
        String generateBody = "{\"quarter\":\"" + QUARTER + "\"}";
        MvcResult generated = generate(admin, generateBody, generateKey)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.statusLabel").value("DRAFT"))
                .andExpect(jsonPath("$.data.groups.length()").value(2))
                .andExpect(jsonPath("$.data.pool.length()").value(0))
                .andReturn();
        assertThat(auditCount("FIXED_GROUP_GENERATE")).isEqualTo(1);
        assertThat(outboxCount("FIXED_GROUP_PUBLISHED")).isZero();
        // 同一 Idempotency-Key 重放不重复生成周期。
        generate(admin, generateBody, generateKey)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(cycleIdOf(QUARTER)));
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM fixed_group_cycle WHERE quarter = ?", Integer.class, QUARTER))
                .isEqualTo(1);
        Long cycleId = ((Number) JsonPath.read(
                generated.getResponse().getContentAsString(), "$.data.id")).longValue();
        String fingerprint = JsonPath.read(
                generated.getResponse().getContentAsString(), "$.data.rosterFingerprint");

        generate(admin, "{\"quarter\":\"" + QUARTER + "\"}", key())
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42202));

        List<Integer> group1 = JsonPath.read(
                generated.getResponse().getContentAsString(),
                "$.data.groups[0].members[*].playerId");
        List<Integer> group2 = JsonPath.read(
                generated.getResponse().getContentAsString(),
                "$.data.groups[1].members[*].playerId");
        List<Integer> movedGroup1 = new ArrayList<>(group1.subList(0, group1.size() - 1));
        List<Integer> movedGroup2 = new ArrayList<>(group2);
        movedGroup2.add(group1.get(group1.size() - 1));
        String adjustBody = adjustBody(movedGroup1, movedGroup2, fingerprint);

        mockMvc.perform(patch("/api/v1/b/fixed-groups/cycles/" + cycleId)
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustBody.replace(fingerprint, "0".repeat(64))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40925));
        mockMvc.perform(patch("/api/v1/b/fixed-groups/cycles/" + cycleId)
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups[0].members.length()")
                        .value(group1.size() - 1));
        assertThat(auditCount("FIXED_GROUP_ADJUST")).isEqualTo(1);

        mockMvc.perform(post("/api/v1/b/fixed-groups/cycles/" + cycleId + "/publish")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.statusLabel").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.publishedAt").isNotEmpty());
        assertThat(outboxCount("FIXED_GROUP_PUBLISHED")).isEqualTo(1);
        assertThat(auditCount("FIXED_GROUP_PUBLISH")).isEqualTo(1);

        mockMvc.perform(post("/api/v1/b/fixed-groups/cycles/" + cycleId + "/publish")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40923));
        generate(admin, "{\"quarter\":\"" + QUARTER + "\"}", key())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40923));
        mockMvc.perform(patch("/api/v1/b/fixed-groups/cycles/" + cycleId)
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40923));

        Long outPlayer = ((Number) group1.get(0)).longValue();
        Long inPlayer = ((Number) group2.get(0)).longValue();
        mockMvc.perform(post("/api/v1/b/fixed-groups/cycles/" + cycleId + "/swaps")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(swapBody(1, outPlayer, 2, inPlayer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1));
        Long outGroupId = groupIdOf(cycleId, 1);
        Long inGroupId = groupIdOf(cycleId, 2);
        assertThat(memberGroupId(cycleId, outPlayer)).isEqualTo(inGroupId);
        assertThat(memberGroupId(cycleId, inPlayer)).isEqualTo(outGroupId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM fixed_group_swap WHERE cycle_id = ?", Integer.class, cycleId))
                .isEqualTo(1);
        assertThat(auditCount("FIXED_GROUP_SWAP")).isEqualTo(1);

        mockMvc.perform(post("/api/v1/b/fixed-groups/cycles/" + cycleId + "/swaps")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(swapBody(1, outPlayer, 1, inPlayer)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40924));
    }

    @Test
    void generateRejectsRosterBelowTwoGroups() throws Exception {
        players(7);
        Cookie admin = bLogin("13910007031", "ADMIN");
        generate(admin, "{\"quarter\":\"" + QUARTER + "\"}", key())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40925));
    }

    @Test
    void duplicateDraftRequiresConfirmation() throws Exception {
        players(8);
        Cookie admin = bLogin("13910007032", "ADMIN");
        MvcResult generated = generate(admin, "{\"quarter\":\"" + QUARTER + "\"}", key())
                .andExpect(status().isOk())
                .andReturn();
        assertThat(generated.getResponse().getContentAsString()).contains("\"status\":0");
        generate(admin, "{\"quarter\":\"" + QUARTER + "\",\"confirm\":true}", key())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groups.length()").value(2));
    }

    @Test
    void pairingsListMatchesInQuarterWithSides() throws Exception {
        List<Long> players = players(16);
        Long cycleId = seedCycle(QUARTER, 1, List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)), List.of());
        List<Long> groupIds = jdbc.queryForList(
                "SELECT id FROM fixed_group WHERE cycle_id = ? ORDER BY group_no",
                Long.class, cycleId);

        LocalDateTime inQuarter = LocalDateTime.of(2027, 2, 10, 19, 0);
        Long groupedMatch = insertMatch("组对比赛", inQuarter);
        Long earlierMatch = insertMatch("上季度比赛", LocalDateTime.of(2026, 12, 1, 19, 0));
        Long groupingId = insertGrouping(groupedMatch);
        insertSides(groupingId, groupIds.get(0), groupIds.get(1), groupIds.get(2), groupIds.get(3));
        Long earlierGrouping = insertGrouping(earlierMatch);
        insertSides(earlierGrouping, groupIds.get(0), groupIds.get(1), groupIds.get(2), groupIds.get(3));

        Cookie admin = bLogin("13910007041", "ADMIN");
        mockMvc.perform(get("/api/v1/b/fixed-groups/cycles/" + cycleId + "/pairings").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].matchId").value(groupedMatch))
                .andExpect(jsonPath("$.data.items[0].matchTitle").value("组对比赛"))
                .andExpect(jsonPath("$.data.items[0].sideA.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].sideB.length()").value(2));
    }

    // ---------------------------------------------------------------- helpers

    private List<String> phones = new ArrayList<>();

    private List<Long> players(int count) {
        phones = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            String phone = "1391008%04d".formatted(index);
            phones.add(phone);
            Long userId = insertUser(phone, "PLAYER");
            int position = index % 4;
            jdbc.update("""
                    INSERT INTO player (team_id, user_id, name, jersey, type, position,
                                        secondary_position, third_position, skill)
                    VALUES (1, ?, ?, ?, 1, ?, ?, ?, 3)
                    """, userId, "季度球员" + index, index + 1, position,
                    (position + 1) % 4, (position + 2) % 4);
            ids.add(jdbc.queryForObject(
                    "SELECT id FROM player WHERE user_id = ?", Long.class, userId));
        }
        return ids;
    }

    private String playerPhone(int index) {
        return phones.get(index);
    }

    private Long seedCycle(String quarter, int status, List<List<Long>> groups, List<Long> pool) {
        return switch (quarter) {
            case "2026Q4" -> seedCycle(quarter, status, groups, pool, "2026-07-01", "2026-09-15");
            default -> seedCycle(quarter, status, groups, pool, "2026-10-01", "2026-12-15");
        };
    }

    private Long seedCycle(String quarter, int status, List<List<Long>> groups, List<Long> pool,
                           String windowStart, String statsDate) {
        List<Long> roster = new ArrayList<>();
        groups.forEach(roster::addAll);
        roster.addAll(pool);
        jdbc.update("""
                INSERT INTO fixed_group_cycle (team_id, quarter, stats_window_start, stats_window_end,
                    status, seed, roster_fingerprint, generated_at, published_at)
                VALUES (1, ?, ?, ?, ?, 42, ?, NOW(3), ?)
                """, quarter, windowStart, statsDate, status,
                FixedGroupFingerprint.of(roster),
                status == 1 ? java.sql.Timestamp.valueOf(ShanghaiTime.now()) : null);
        Long cycleId = jdbc.queryForObject(
                "SELECT id FROM fixed_group_cycle WHERE quarter = ?", Long.class, quarter);
        int rank = 1;
        for (int groupIndex = 0; groupIndex < groups.size(); groupIndex++) {
            int groupNo = groupIndex + 1;
            jdbc.update("""
                    INSERT INTO fixed_group (team_id, cycle_id, group_no, name)
                    VALUES (1, ?, ?, ?)
                    """, cycleId, groupNo, FixedGroupNames.name(groupNo));
            Long groupId = jdbc.queryForObject(
                    "SELECT id FROM fixed_group WHERE cycle_id = ? AND group_no = ?",
                    Long.class, cycleId, groupNo);
            for (Long playerId : groups.get(groupIndex)) {
                insertMember(cycleId, groupId, playerId, rank++);
            }
        }
        for (Long playerId : pool) {
            insertMember(cycleId, null, playerId, rank++);
        }
        return cycleId;
    }

    private void insertMember(Long cycleId, Long groupId, Long playerId, int rankNo) {
        Integer position = jdbc.queryForObject(
                "SELECT position FROM player WHERE id = ?", Integer.class, playerId);
        jdbc.update("""
                INSERT INTO fixed_group_member (team_id, cycle_id, group_id, player_id, rank_no,
                    attendance_present, attendance_total, attendance_rate, star, win_rate,
                    goals, assists, position, secondary_position, third_position)
                VALUES (1, ?, ?, ?, ?, 1, 1, 1.0000, 3.00, NULL, 0, 0, ?, ?, ?)
                """, cycleId, groupId, playerId, rankNo, position,
                (position + 1) % 4, (position + 2) % 4);
    }

    private Cookie guest(String phone) throws Exception {
        Long userId = insertUser(phone, "GUEST");
        insertPlayer(userId, "外挂球员", 90, 0);
        return cLogin(phone, PASSWORD);
    }

    private Cookie pending(String phone) throws Exception {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 0)", phone);
        Long userId = userId(phone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                userId, roleId("PLAYER"));
        return cLogin(phone, PASSWORD);
    }

    private ResultActions generate(Cookie cookie, String body, String key) throws Exception {
        return mockMvc.perform(post("/api/v1/b/fixed-groups/cycles/generate")
                .cookie(cookie)
                .with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String adjustBody(List<Integer> group1, List<Integer> group2,
                                     String fingerprint) {
        return """
                {"groups":[{"groupNo":1,"playerIds":%s},{"groupNo":2,"playerIds":%s}],
                 "pool":[],"expectedFingerprint":"%s"}
                """.formatted(group1, group2, fingerprint);
    }

    private static String swapBody(int outGroupNo, Long outPlayerId,
                                   int inGroupNo, Long inPlayerId) {
        return """
                {"outGroupNo":%d,"outPlayerId":%d,"inGroupNo":%d,"inPlayerId":%d}
                """.formatted(outGroupNo, outPlayerId, inGroupNo, inPlayerId);
    }

    private Long cycleIdOf(String quarter) {
        return jdbc.queryForObject(
                "SELECT id FROM fixed_group_cycle WHERE quarter = ?", Long.class, quarter);
    }

    private Long groupIdOf(Long cycleId, int groupNo) {
        return jdbc.queryForObject("""
                SELECT id FROM fixed_group WHERE cycle_id = ? AND group_no = ?
                """, Long.class, cycleId, groupNo);
    }

    private Long memberGroupId(Long cycleId, Long playerId) {
        return jdbc.queryForObject("""
                SELECT group_id FROM fixed_group_member WHERE cycle_id = ? AND player_id = ?
                """, Long.class, cycleId, playerId);
    }

    private int outboxCount(String eventType) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_event WHERE event_type = ?", Integer.class, eventType);
    }

    private int auditCount(String action) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                """, Integer.class, action);
    }

    private Long insertMatch(String title, LocalDateTime start) {
        LocalDateTime end = start.plus(Duration.ofHours(2));
        long seasonNo = jdbc.queryForObject("""
                SELECT COALESCE(MAX(season_match_no), 0) + 1
                FROM team_match WHERE team_id = 1 AND season = ?
                """, Long.class, String.valueOf(start.getYear()));
        long totalNo = jdbc.queryForObject(
                "SELECT COALESCE(MAX(total_match_no), 0) + 1 FROM team_match WHERE team_id = 1",
                Long.class);
        jdbc.update("""
                INSERT INTO team_match (team_id, title, type, start_at, end_at, signup_deadline,
                    cancel_lock, venue, season, home_team_name, away_team_name, our_side, status,
                    manual_status, capacity, guest_capacity, waitlist_capacity, include_guests,
                    season_match_no, total_match_no, created_by)
                VALUES (1, ?, 1, ?, ?, ?, ?, '测试场地', ?, '橙队', '兰队', NULL, 2, 1, 30, 4, 2, 1,
                        ?, ?, 1)
                """, title, start, end, start.toLocalDate().atStartOfDay(),
                start.toLocalDate().atStartOfDay().plusHours(1), String.valueOf(start.getYear()),
                seasonNo, totalNo);
        return jdbc.queryForObject("SELECT id FROM team_match WHERE title = ?", Long.class, title);
    }

    private Long insertGrouping(Long matchId) {
        jdbc.update("""
                INSERT INTO match_grouping (match_id, strategy, manual_weight, auto_weight,
                    roster_fingerprint, generated_at, created_by)
                VALUES (?, 2, 100.00, 0.00, ?, NOW(3), 1)
                """, matchId, "a".repeat(64));
        return jdbc.queryForObject(
                "SELECT id FROM match_grouping WHERE match_id = ?", Long.class, matchId);
    }

    private void insertSides(Long groupingId, Long group1, Long group2, Long group3, Long group4) {
        jdbc.update("""
                INSERT INTO match_grouping_fixed_group (team_id, grouping_id, side, fixed_group_id)
                VALUES (1, ?, 0, ?), (1, ?, 0, ?), (1, ?, 1, ?), (1, ?, 1, ?)
                """, groupingId, group1, groupingId, group2, groupingId, group3, groupingId, group4);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }
}
