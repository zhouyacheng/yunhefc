package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.fixedgroup.domain.FixedGroupFingerprint;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * GRP-03 策略 2「按固定小组」（P-191 实施票 05）：选组校验、缺席补位、侧别映射、
 * C03 读取、保存快照、玩家级调整与权限。
 */
class GroupingFixedGroupIT extends AccountITSupport {

    private static final String QUARTER = "2027Q1";
    private static final String SEASON = QUARTER.substring(0, 4);
    private static final LocalDate QUARTER_START =
            FixedGroupWindow.ofQuarter(QUARTER).quarterStart();

    @Test
    void strategyTwoRequiresPublishedCycleAndValidGroupSelection() throws Exception {
        Cookie admin = bLogin("13910005001", "ADMIN");
        List<Long> players = players(16);
        Long matchId = lockedMatch("固定小组未公示");
        register(matchId, players.get(0), 1);
        register(matchId, players.get(1), 1);
        generate(admin, matchId, body(List.of(1L, 2L), List.of(3L, 4L)), key())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40922))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("未公示")));

        seedPublishedCycle(List.of(players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)), List.of());
        for (Long playerId : players.subList(2, players.size())) {
            register(matchId, playerId, 1);
        }

        generate(admin, matchId, body(List.of(), List.of(3L)), key())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        generate(admin, matchId, body(List.of(1L, 2L, 3L, 4L, 5L), List.of()), key())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        generate(admin, matchId, body(List.of(1L, 1L), List.of(3L)), key())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        generate(admin, matchId, body(List.of(1L, 2L), List.of(2L, 3L)), key())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        generate(admin, matchId, body(List.of(1L, 2L), List.of(3L, 99L)), key())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        // P-193：每侧 1–4 组均为合法选择，单组也可生成。
        generate(admin, matchId, body(List.of(1L), List.of(3L)), key())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grouping.fixedGroups.A.length()").value(1))
                .andExpect(jsonPath("$.data.grouping.fixedGroups.B.length()").value(1));
    }

    @Test
    void strategyTwoAcceptsFourGroupsPerSide() throws Exception {
        Cookie admin = bLogin("13910005061", "ADMIN");
        List<Long> players = players(34);
        Long matchId = lockedMatch("固定小组每队四组");
        List<List<Long>> groups = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            groups.add(players.subList(index * 4, index * 4 + 4));
        }
        seedPublishedCycle(groups, players.subList(32, 34));
        for (Long playerId : players) {
            register(matchId, playerId, 1);
        }

        generate(admin, matchId, body(List.of(1L, 2L, 3L, 4L), List.of(5L, 6L, 7L, 8L)), key())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grouping.fixedGroups.A.length()").value(4))
                .andExpect(jsonPath("$.data.grouping.fixedGroups.B.length()").value(4))
                .andExpect(jsonPath("$.data.grouping.teams.A.length()").value(16))
                .andExpect(jsonPath("$.data.grouping.teams.B.length()").value(16));
    }

    @Test
    void fillsAbsentFixedMembersFromPoolByPositionAndLeastFilled() throws Exception {
        Cookie admin = bLogin("13910005011", "ADMIN");
        List<Long> players = players(18);
        Long matchId = lockedMatch("固定小组补位");
        // 机动池球员改为后卫/前锋，验证补位按位置优先。
        jdbc.update("UPDATE player SET position = 1 WHERE id = ?", players.get(16));
        jdbc.update("UPDATE player SET position = 3 WHERE id = ?", players.get(17));
        // 固定组 1–4 各 4 人；机动池 17/18。
        Long cycleId = seedPublishedCycle(List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)),
                players.subList(16, 18));
        // A 侧两组的前锋（4 号、8 号）都缺席，整侧缺前锋；B 侧满员。
        for (int index : new int[]{0, 1, 2, 4, 5, 6, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17}) {
            register(matchId, players.get(index), 1);
        }

        MvcResult result = generate(admin, matchId, body(List.of(1L, 2L), List.of(3L, 4L)), key())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grouping.strategy").value(2))
                .andExpect(jsonPath("$.data.grouping.fixedGroups.A.length()").value(2))
                .andExpect(jsonPath("$.data.grouping.fixedGroups.B.length()").value(2))
                .andExpect(jsonPath("$.data.grouping.fills.length()").value(2))
                .andExpect(jsonPath("$.data.grouping.teams.A.length()").value(8))
                .andExpect(jsonPath("$.data.grouping.teams.B.length()").value(8))
                .andReturn();
        String json = result.getResponse().getContentAsString();
        List<Integer> fillPlayers = JsonPath.read(json, "$.data.grouping.fills[*].playerId");
        List<String> reasons = JsonPath.read(json, "$.data.grouping.fills[*].reason");
        assertThat(fillPlayers).containsExactlyInAnyOrder(
                players.get(17).intValue(), players.get(16).intValue());
        assertThat(reasons).contains("POSITION_MATCH", "LEAST_FILLED");
        List<Integer> sideA = JsonPath.read(json, "$.data.grouping.teams.A[*].playerId");
        assertThat(sideA).contains(players.get(17).intValue());

        Long groupingId = jdbc.queryForObject(
                "SELECT id FROM match_grouping WHERE match_id = ?", Long.class, matchId);
        List<Integer> sides = jdbc.queryForList(
                "SELECT side FROM match_grouping_fixed_group WHERE grouping_id = ? ORDER BY side",
                Integer.class, groupingId);
        assertThat(sides).containsExactly(0, 0, 1, 1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM match_grouping_fixed_group m
                JOIN fixed_group g ON g.id = m.fixed_group_id
                WHERE m.grouping_id = ? AND g.cycle_id = ?
                """, Integer.class, groupingId, cycleId)).isEqualTo(4);
    }

    @Test
    void playerReadShowsSidesAndFillsAndSaveKeepsThem() throws Exception {
        Cookie admin = bLogin("13910005021", "ADMIN");
        List<Long> players = players(18);
        Long matchId = lockedMatch("固定小组读取");
        seedPublishedCycle(List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)),
                players.subList(16, 18));
        // 3 号与 11 号缺席，机动池 17/18 补位。
        for (int index = 0; index < 18; index++) {
            if (index == 3 || index == 11) {
                continue;
            }
            register(matchId, players.get(index), 1);
        }
        MvcResult generated = generate(admin, matchId, body(List.of(1L, 2L), List.of(3L, 4L)), key())
                .andExpect(status().isOk())
                .andReturn();
        String fingerprint = JsonPath.read(
                generated.getResponse().getContentAsString(),
                "$.data.grouping.rosterFingerprint");

        Cookie player = cLogin(phone(1), "Player123!");
        assertGroupingHiddenFromPlayer(player, matchId);

        MvcResult saved = mockMvc.perform(post("/api/v1/b/matches/" + matchId + "/grouping/save")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"expectedFingerprint":"%s","confirm":true}
                                """.formatted(fingerprint)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.snapshot.strategy").value(2))
                .andExpect(jsonPath("$.data.snapshot.fixedGroups.A.length()").value(2))
                .andExpect(jsonPath("$.data.snapshot.fills.length()").value(2))
                .andReturn();
        assertThat(saved.getResponse().getContentAsString()).contains("FIXED_GROUPS");

        mockMvc.perform(get("/api/v1/c/matches/" + matchId + "/grouping").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.savedAt").exists())
                .andExpect(jsonPath("$.data.strategy").value(2))
                .andExpect(jsonPath("$.data.strategyLabel").value("FIXED_GROUPS"))
                .andExpect(jsonPath("$.data.fixedGroups.A[0].groupNo").value(1))
                .andExpect(jsonPath("$.data.fills.length()").value(2));
    }

    @Test
    void playerLevelAdjustKeepsFixedSides() throws Exception {
        Cookie admin = bLogin("13910005031", "ADMIN");
        List<Long> players = players(16);
        Long matchId = lockedMatch("固定小组调整");
        seedPublishedCycle(List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)), List.of());
        for (Long playerId : players) {
            register(matchId, playerId, 1);
        }
        MvcResult generated = generate(admin, matchId, body(List.of(1L, 2L), List.of(3L, 4L)), key())
                .andExpect(status().isOk())
                .andReturn();
        String json = generated.getResponse().getContentAsString();
        List<Integer> teamA = new ArrayList<>(JsonPath.read(json, "$.data.grouping.teams.A[*].playerId"));
        List<Integer> teamB = new ArrayList<>(JsonPath.read(json, "$.data.grouping.teams.B[*].playerId"));
        String fingerprint = JsonPath.read(json, "$.data.grouping.rosterFingerprint");
        Integer firstA = teamA.get(0);
        Integer firstB = teamB.get(0);
        teamA.set(0, firstB);
        teamB.set(0, firstA);

        mockMvc.perform(patch("/api/v1/b/matches/" + matchId + "/grouping")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustBody(teamA, teamB, fingerprint)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grouping.strategy").value(2))
                .andExpect(jsonPath("$.data.grouping.fixedGroups.A.length()").value(2));
    }

    @Test
    void readOnlyPlayerCannotGenerate() throws Exception {
        Cookie admin = bLogin("13910005041", "ADMIN");
        List<Long> players = players(16);
        Long matchId = lockedMatch("固定小组权限");
        seedPublishedCycle(List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)), List.of());
        for (Long playerId : players) {
            register(matchId, playerId, 1);
        }
        Cookie playerBackend = bLoginExisting(phone(0));
        mockMvc.perform(get("/api/v1/b/matches/" + matchId + "/grouping").cookie(playerBackend))
                .andExpect(status().isOk());
        generate(playerBackend, matchId, body(List.of(1L, 2L), List.of(3L, 4L)), key())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    void fillsAbsentFixedMembersFromNewlyJoinedActivePlayers() throws Exception {
        Cookie admin = bLogin("13910005071", "ADMIN");
        List<Long> players = players(17);
        Long matchId = lockedMatch("固定小组新入队补位");
        // 周期只包含前 16 人；第 17 人是生成后新入队的正式 ACTIVE 球员。
        seedPublishedCycle(List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)), List.of());
        // 1 号缺席，A 侧缺 1 人；其余固定组成员与新入队球员均确认报名。
        for (int index = 1; index < 17; index++) {
            register(matchId, players.get(index), 1);
        }

        MvcResult result = generate(admin, matchId, body(List.of(1L, 2L), List.of(3L, 4L)), key())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grouping.fills.length()").value(1))
                .andReturn();

        List<Integer> fillPlayers = JsonPath.read(result.getResponse().getContentAsString(),
                "$.data.grouping.fills[*].playerId");
        assertThat(fillPlayers).containsExactly(players.get(16).intValue());
    }

    @Test
    void strategyTwoRejectsWhenMatchQuarterHasNoPublishedCycle() throws Exception {
        Cookie admin = bLogin("13910005081", "ADMIN");
        List<Long> players = players(16);
        Long matchId = lockedMatch("固定小组跨季度",
                QUARTER_START.plusMonths(3).plusDays(14).atTime(19, 0));
        seedPublishedCycle(List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16)), List.of());
        for (Long playerId : players) {
            register(matchId, playerId, 1);
        }

        generate(admin, matchId, body(List.of(1L, 2L), List.of(3L, 4L)), key())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40922));
    }

    @Test
    void selectsThePublishedCycleForTheMatchQuarter() throws Exception {
        Cookie admin = bLogin("13910005091", "ADMIN");
        List<Long> players = players(16);
        List<List<Long>> groups = List.of(
                players.subList(0, 4), players.subList(4, 8),
                players.subList(8, 12), players.subList(12, 16));
        seedPublishedCycle("2026Q4", groups, List.of());
        Long currentCycle = seedPublishedCycle(QUARTER, groups, List.of());
        Long matchId = lockedMatch("固定小组按比赛季度选组");
        for (Long playerId : players) {
            register(matchId, playerId, 1);
        }
        List<Long> currentGroups = jdbc.queryForList(
                "SELECT id FROM fixed_group WHERE cycle_id = ? ORDER BY group_no",
                Long.class, currentCycle);

        generate(admin, matchId,
                body(List.of(currentGroups.get(0), currentGroups.get(1)),
                        List.of(currentGroups.get(2), currentGroups.get(3))), key())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.grouping.fixedGroups.A[0].id")
                        .value(currentGroups.get(0).intValue()))
                .andExpect(jsonPath("$.data.grouping.fixedGroups.B[0].id")
                        .value(currentGroups.get(2).intValue()));
    }

    // ---------------------------------------------------------------- fixtures

    private List<Long> players(int count) {
        List<Long> ids = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            String phone = phone(index);
            Long userId = insertUser(phone, "PLAYER");
            int position = index % 4;
            jdbc.update("""
                    INSERT INTO player (team_id, user_id, name, jersey, type, position,
                                        secondary_position, third_position, skill)
                    VALUES (1, ?, ?, ?, 1, ?, ?, ?, 3)
                    """, userId, "固定球员" + index, index + 1, position,
                    (position + 1) % 4, (position + 2) % 4);
            ids.add(jdbc.queryForObject(
                    "SELECT id FROM player WHERE user_id = ?", Long.class, userId));
        }
        return ids;
    }

    private static String phone(int index) {
        return "1391006%04d".formatted(index);
    }

    private Long seedPublishedCycle(List<List<Long>> groups, List<Long> pool) {
        return seedPublishedCycle(QUARTER, groups, pool);
    }

    private Long seedPublishedCycle(String quarter, List<List<Long>> groups, List<Long> pool) {
        List<Long> roster = new ArrayList<>();
        groups.forEach(roster::addAll);
        roster.addAll(pool);
        FixedGroupWindow window = FixedGroupWindow.ofQuarter(quarter);
        jdbc.update("""
                INSERT INTO fixed_group_cycle (team_id, quarter, stats_window_start, stats_window_end,
                    status, seed, roster_fingerprint, generated_at, published_at)
                VALUES (1, ?, ?, ?, 1, 42, ?, NOW(3), NOW(3))
                """, quarter, window.windowStart(), window.statsDate(),
                FixedGroupFingerprint.of(roster));
        Long cycleId = jdbc.queryForObject(
                "SELECT id FROM fixed_group_cycle WHERE quarter = ?", Long.class, quarter);
        int rank = 1;
        for (int groupIndex = 0; groupIndex < groups.size(); groupIndex++) {
            int groupNo = groupIndex + 1;
            jdbc.update("""
                    INSERT INTO fixed_group (team_id, cycle_id, group_no, name)
                    VALUES (1, ?, ?, ?)
                    """, cycleId, groupNo, groupName(groupNo));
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

    private Long lockedMatch(String title) {
        // 周期固定为 2027Q1，比赛开赛日从周期季度推导，B06 才能按比赛季度找到已公示周期。
        return lockedMatch(title, QUARTER_START.plusDays(14).atTime(19, 0));
    }

    private Long lockedMatch(String title, LocalDateTime start) {
        LocalDateTime end = start.plus(Duration.ofHours(2));
        long seasonNo = jdbc.queryForObject("""
                SELECT COALESCE(MAX(season_match_no), 0) + 1
                FROM team_match WHERE team_id = 1 AND season = ?
                """, Long.class, SEASON);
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
                start.toLocalDate().atStartOfDay().plusHours(1), SEASON, seasonNo, totalNo);
        return jdbc.queryForObject("SELECT id FROM team_match WHERE title = ?", Long.class, title);
    }

    private void register(Long matchId, Long playerId, int type) {
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, ?, 0, NOW(3))
                """, matchId, playerId, type);
    }

    private void assertGroupingHiddenFromPlayer(Cookie player, Long matchId) throws Exception {
        mockMvc.perform(get("/api/v1/c/matches/" + matchId + "/grouping").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.teams.A.length()").value(0))
                .andExpect(jsonPath("$.data.teams.B.length()").value(0))
                .andExpect(jsonPath("$.data.diff").value(0))
                .andExpect(jsonPath("$.data.warnings.length()").value(0))
                .andExpect(jsonPath("$.data.savedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.strategy").value(nullValue()))
                .andExpect(jsonPath("$.data.strategyLabel").value(nullValue()))
                .andExpect(jsonPath("$.data.fixedGroups").value(nullValue()))
                .andExpect(jsonPath("$.data.fills").value(nullValue()));
    }

    private ResultActions generate(Cookie cookie, Long matchId, String body, String key)
            throws Exception {
        return mockMvc.perform(post("/api/v1/b/matches/" + matchId + "/grouping/generate")
                .cookie(cookie)
                .with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String body(List<Long> sideA, List<Long> sideB) {
        return """
                {"strategy":2,"fixedGroups":{"A":%s,"B":%s}}
                """.formatted(sideA, sideB);
    }

    private static String adjustBody(List<Integer> teamA, List<Integer> teamB, String fingerprint) {
        return """
                {"teams":{"A":%s,"B":%s},"expectedFingerprint":"%s"}
                """.formatted(teamA, teamB, fingerprint);
    }

    private static String groupName(int groupNo) {
        return com.yunhefc.fixedgroup.domain.FixedGroupNames.name(groupNo);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

}
