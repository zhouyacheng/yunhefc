package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.grouping.GroupingReadPort;
import com.yunhefc.contracts.grouping.SavedGroupingSnapshot;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.grouping.application.GroupingApplicationService;
import com.yunhefc.grouping.application.GroupingAutoApplicationService;
import com.yunhefc.stats.application.StatsRollupApplicationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 自动分组定时任务：每周六 12:00 按星级均衡生成并保存，受全局开关控制且不覆盖已有分组。
 */
class GroupingAutoIT extends IntegrationTestSupport {

    @Autowired
    private GroupingAutoApplicationService autoGroupingService;

    @Autowired
    private GroupingApplicationService groupingApplicationService;

    @Autowired
    private GroupingReadPort groupingReadPort;

    @Autowired
    private StatsRollupApplicationService rollupService;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoSpyBean
    private AuditRecorder auditRecorder;

    @Test
    void generatesAndSavesStarBalancedGroupingWithSystemAudit() {
        Long matchId = insertMatch("自动分组队内赛", 1, 2, 1, ShanghaiTime.now().plus(Duration.ofHours(4)), 0);
        Long p1 = insertPlayer("13900009001", "自动一", 1, 1, "4.50");
        Long p2 = insertPlayer("13900009002", "自动二", 1, 2, "4.00");
        Long p3 = insertPlayer("13900009003", "自动三", 1, 3, "3.50");
        Long p4 = insertPlayer("13900009004", "自动四", 1, 1, "3.00");
        register(matchId, p1, 1);
        register(matchId, p2, 1);
        register(matchId, p3, 1);
        register(matchId, p4, 1);

        assertThat(autoGroupingService.generateLockedMatches()).isEqualTo(1);

        Map<String, Object> grouping = jdbc.queryForMap("""
                SELECT id, strategy, manual_weight, auto_weight, roster_fingerprint,
                       generated_at, saved_at, created_by
                FROM match_grouping WHERE match_id = ?
                """, matchId);
        assertThat(((Number) grouping.get("strategy")).intValue()).isZero();
        assertThat(new BigDecimal(grouping.get("manual_weight").toString()))
                .isEqualByComparingTo("100.00");
        assertThat(new BigDecimal(grouping.get("auto_weight").toString()))
                .isEqualByComparingTo("0.00");
        assertThat(grouping.get("roster_fingerprint").toString()).hasSize(64);
        assertThat(grouping.get("generated_at")).isNotNull();
        assertThat(grouping.get("saved_at")).isNotNull();
        assertThat(((Number) grouping.get("created_by")).longValue()).isZero();

        Long groupingId = ((Number) grouping.get("id")).longValue();
        List<Map<String, Object>> players = jdbc.queryForList("""
                SELECT player_id, team, manual_score, auto_score, final_score
                FROM match_grouping_player WHERE grouping_id = ? ORDER BY player_id
                """, groupingId);
        assertThat(players).hasSize(4);
        assertThat(players).extracting(row -> ((Number) row.get("player_id")).longValue())
                .containsExactlyInAnyOrder(p1, p2, p3, p4);
        assertThat(players).allSatisfy(row -> {
            assertThat(row.get("auto_score")).isNull();
            assertThat(new BigDecimal(row.get("manual_score").toString()))
                    .isEqualByComparingTo(new BigDecimal(row.get("final_score").toString()));
        });
        assertThat(players).extracting(row -> ((Number) row.get("team")).intValue())
                .containsOnly(0, 1);

        JsonNode audit = latestAuditPayload("grouping.generate");
        assertThat(audit.path("actorName").asText()).isEqualTo("系统");
        assertThat(audit.get("actorUserId").isNull()).isTrue();
        assertThat(audit.path("targetType").asText()).isEqualTo("team_match");
        assertThat(audit.path("targetId").asLong()).isEqualTo(matchId);
        assertThat(audit.get("beforeJson").isNull()).isTrue();
        JsonNode after = parseJson(audit.path("afterJson").asText());
        assertThat(after.path("strategy").asInt()).isZero();
        assertThat(after.get("savedAt").isTextual()).isTrue();

        assertThat(autoGroupingService.generateLockedMatches()).isZero();
        assertThat(auditCount("grouping.generate")).isEqualTo(1);

        withPrincipal(() -> assertThat(groupingApplicationService.clear(matchId).cleared()).isTrue());
        assertThat(groupingCount(matchId)).isZero();
        assertThat(auditCount("grouping.clear")).isEqualTo(1);
        assertThat(autoGroupingService.generateLockedMatches()).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM match_grouping WHERE match_id = ? AND saved_at IS NOT NULL
                """, Integer.class, matchId)).isEqualTo(1);
        assertThat(auditCount("grouping.generate")).isEqualTo(2);
    }

    @Test
    void autoSavedGroupingIsReadableAndCountsForWinRate() {
        Long matchId = insertMatch("自动分组胜率", 1, 2, 1, ShanghaiTime.now().plus(Duration.ofHours(4)), 0);
        Long p1 = insertPlayer("13900009051", "胜率一", 1, 1, "4.00");
        Long p2 = insertPlayer("13900009052", "胜率二", 1, 2, "3.00");
        register(matchId, p1, 1);
        register(matchId, p2, 1);

        assertThat(autoGroupingService.generateLockedMatches()).isEqualTo(1);

        SavedGroupingSnapshot snapshot = groupingReadPort.findSavedByMatch(matchId).orElseThrow();
        assertThat(snapshot.savedAt()).isNotNull();
        assertThat(snapshot.playerTeams()).containsOnlyKeys(p1, p2)
                .containsValues(0, 1);
        Map<Long, Integer> teams = snapshot.playerTeams();

        LocalDateTime start = ShanghaiTime.now().minus(Duration.ofHours(3));
        jdbc.update("""
                UPDATE team_match SET status = 4, score_home = 2, score_away = 1,
                    start_at = ?, end_at = ?
                WHERE id = ?
                """, start, start.plusHours(2), matchId);
        rollupService.rollUpAllSeasons();

        for (Long playerId : List.of(p1, p2)) {
            Map<String, Object> stats = jdbc.queryForMap("""
                    SELECT internal_appearances, internal_wins FROM player_stats_summary
                    WHERE team_id = 1 AND player_id = ? AND season = 'AUTO'
                    """, playerId);
            assertThat(((Number) stats.get("internal_appearances")).intValue()).isEqualTo(1);
            int expectedWins = teams.get(playerId) == 0 ? 1 : 0;
            assertThat(((Number) stats.get("internal_wins")).intValue()).isEqualTo(expectedWins);
        }
    }

    @Test
    void rollsBackFailedGenerationAtomically() {
        Long matchId = insertMatch("自动分组回滚", 1, 2, 1, ShanghaiTime.now().plus(Duration.ofHours(4)), 0);
        Long p1 = insertPlayer("13900009061", "回滚一", 1, 1, "4.00");
        Long p2 = insertPlayer("13900009062", "回滚二", 1, 2, "3.00");
        register(matchId, p1, 1);
        register(matchId, p2, 1);
        doThrow(new IllegalStateException("audit failed"))
                .when(auditRecorder).record(anyLong(), any(), any(), any(), any(), anyLong(),
                        any(), any());

        assertThat(autoGroupingService.generateLockedMatches()).isZero();

        assertThat(groupingCount(matchId)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM match_grouping_player p
                JOIN match_grouping g ON g.id = p.grouping_id
                WHERE g.match_id = ?
                """, Integer.class, matchId)).isZero();
        assertThat(auditCount("grouping.generate")).isZero();
    }

    @Test
    void skipsWhenGlobalSwitchIsOff() {
        Long matchId = insertMatch("自动分组关闭", 1, 2, 1, ShanghaiTime.now().plus(Duration.ofHours(4)), 0);
        Long p1 = insertPlayer("13900009011", "关闭一", 1, 1, "4.00");
        Long p2 = insertPlayer("13900009012", "关闭二", 1, 2, "3.00");
        register(matchId, p1, 1);
        register(matchId, p2, 1);
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.autoGroupingEnabled', CAST('false' AS JSON), 'BOOLEAN')
                """);

        assertThat(autoGroupingService.generateLockedMatches()).isZero();
        assertThat(groupingCount(matchId)).isZero();
        assertThat(auditCount("grouping.generate")).isZero();
    }

    @Test
    void skipsIneligibleMatchesAndKeepsExistingDraft() {
        LocalDateTime now = ShanghaiTime.now();
        Long eligibleTraining = insertMatch("自动分组训练赛", 2, 2, 1, now.plus(Duration.ofHours(4)), 0);
        insertCandidates(eligibleTraining, "13900009020", 2);

        Long notLocked = insertMatch("自动分组未锁定", 1, 1, 1, now.plus(Duration.ofHours(4)), 0);
        insertCandidates(notLocked, "13900009022", 2);

        Long external = insertMatch("自动分组对外赛", 0, 2, 0, now.plus(Duration.ofHours(4)), 0);
        insertCandidates(external, "13900009024", 2);

        Long started = insertMatch("自动分组已开赛", 1, 2, 1, now.minus(Duration.ofMinutes(10)), 0);
        insertCandidates(started, "13900009026", 2);

        Long deleted = insertMatch("自动分组已删除", 1, 2, 1, now.plus(Duration.ofHours(4)), 1);
        insertCandidates(deleted, "13900009028", 2);

        Long single = insertMatch("自动分组单人", 1, 2, 1, now.plus(Duration.ofHours(4)), 0);
        Long onlyPlayer = insertPlayer("13900009030", "单人", 1, 1, "3.00");
        register(single, onlyPlayer, 1);

        Long draft = insertMatch("自动分组已有草稿", 1, 2, 1, now.plus(Duration.ofHours(4)), 0);
        insertCandidates(draft, "13900009031", 2);
        jdbc.update("""
                INSERT INTO match_grouping (match_id, strategy, manual_weight, auto_weight,
                    roster_fingerprint, generated_at, saved_at, created_by)
                VALUES (?, 0, 100.00, 0.00, ?, NOW(3), NULL, 1)
                """, draft, "draft-fingerprint");

        Long saved = insertMatch("自动分组已有保存", 1, 2, 1, now.plus(Duration.ofHours(4)), 0);
        insertCandidates(saved, "13900009043", 2);
        jdbc.update("""
                INSERT INTO match_grouping (match_id, strategy, manual_weight, auto_weight,
                    roster_fingerprint, generated_at, saved_at, created_by)
                VALUES (?, 0, 100.00, 0.00, ?, NOW(3), NOW(3), 1)
                """, saved, "saved-fingerprint");
        Long savedGroupingId = jdbc.queryForObject(
                "SELECT id FROM match_grouping WHERE match_id = ?", Long.class, saved);
        Long savedPlayer = jdbc.queryForObject(
                "SELECT MIN(player_id) FROM registration WHERE match_id = ?", Long.class, saved);
        jdbc.update("""
                INSERT INTO match_grouping_player
                    (grouping_id, player_id, team, manual_score, final_score)
                VALUES (?, ?, 0, 3.00, 3.00)
                """, savedGroupingId, savedPlayer);
        LocalDateTime savedAt = jdbc.queryForObject(
                "SELECT saved_at FROM match_grouping WHERE match_id = ?", LocalDateTime.class, saved);

        assertThat(autoGroupingService.generateLockedMatches()).isEqualTo(1);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM match_grouping WHERE match_id = ? AND saved_at IS NOT NULL",
                Integer.class, eligibleTraining)).isEqualTo(1);
        for (Long matchId : List.of(notLocked, external, started, deleted, single)) {
            assertThat(groupingCount(matchId)).as("matchId " + matchId).isZero();
        }
        assertThat(jdbc.queryForObject(
                "SELECT saved_at FROM match_grouping WHERE match_id = ?", LocalDateTime.class, draft))
                .isNull();
        assertThat(jdbc.queryForObject(
                "SELECT roster_fingerprint FROM match_grouping WHERE match_id = ?",
                String.class, saved)).isEqualTo("saved-fingerprint");
        assertThat(jdbc.queryForObject(
                "SELECT saved_at FROM match_grouping WHERE match_id = ?", LocalDateTime.class, saved))
                .isEqualTo(savedAt);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM match_grouping_player WHERE grouping_id = ?
                """, Integer.class, savedGroupingId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT player_id FROM match_grouping_player WHERE grouping_id = ?
                """, Long.class, savedGroupingId)).isEqualTo(savedPlayer);
        assertThat(jdbc.queryForObject("""
                SELECT team FROM match_grouping_player WHERE grouping_id = ?
                """, Integer.class, savedGroupingId)).isZero();
        assertThat(auditCount("grouping.generate")).isEqualTo(1);
    }

    @Test
    void illegalSwitchValueFallsBackToEnabled() {
        Long matchId = insertMatch("自动分组非法配置", 1, 2, 1, ShanghaiTime.now().plus(Duration.ofHours(4)), 0);
        Long p1 = insertPlayer("13900009041", "配置一", 1, 1, "4.00");
        Long p2 = insertPlayer("13900009042", "配置二", 1, 2, "3.00");
        register(matchId, p1, 1);
        register(matchId, p2, 1);
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.autoGroupingEnabled', JSON_QUOTE('abc'), 'BOOLEAN')
                """);

        assertThat(autoGroupingService.generateLockedMatches()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM match_grouping WHERE match_id = ? AND saved_at IS NOT NULL",
                Integer.class, matchId)).isEqualTo(1);
    }

    private void insertCandidates(Long matchId, String phonePrefix, int count) {
        for (int index = 0; index < count; index++) {
            Long playerId = insertPlayer(phonePrefix + index,
                    "候选" + matchId + index, 1, index % 4, index % 2 == 0 ? "4.00" : "3.00");
            register(matchId, playerId, 1);
        }
    }

    private int groupingCount(Long matchId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM match_grouping WHERE match_id = ?", Integer.class, matchId);
    }

    private int auditCount(String action) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                """, Integer.class, action);
    }

    private JsonNode latestAuditPayload(String action) {
        String payload = jdbc.queryForObject("""
                SELECT payload_json FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, action);
        return parseJson(payload);
    }

    private JsonNode parseJson(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new IllegalStateException("无法解析审计负载", ex);
        }
    }

    private void withPrincipal(Runnable action) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                new AuthPrincipal(1L, "13900000000", 1, 1L, "自动分组测试",
                        Set.of("ADMIN"), Set.of("grouping:generate:any")),
                null, List.of(new SimpleGrantedAuthority("grouping:generate:any"))));
        SecurityContextHolder.setContext(context);
        try {
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Long insertMatch(String title, int type, int status, int includeGuests,
                             LocalDateTime startAt, int deleted) {
        LocalDateTime endAt = startAt.plus(Duration.ofHours(2));
        LocalDateTime signupDeadline = startAt.minus(Duration.ofHours(20));
        LocalDateTime cancelLock = signupDeadline.plusMinutes(1);
        long seasonNo = jdbc.queryForObject("""
                SELECT COALESCE(MAX(season_match_no), 0) + 1
                FROM team_match WHERE team_id = 1 AND season = 'AUTO'
                """, Long.class);
        long totalNo = jdbc.queryForObject(
                "SELECT COALESCE(MAX(total_match_no), 0) + 1 FROM team_match WHERE team_id = 1",
                Long.class);
        jdbc.update("""
                INSERT INTO team_match (team_id, title, type, start_at, end_at, signup_deadline,
                    cancel_lock, venue, season, season_match_no, total_match_no,
                    home_team_name, away_team_name, our_side, status, manual_status,
                    capacity, guest_capacity, waitlist_capacity, include_guests, created_by, is_deleted)
                VALUES (1, ?, ?, ?, ?, ?, ?, '测试场地', 'AUTO', ?, ?, '橙队', '兰队', ?, ?, 0,
                        30, 4, 2, ?, 1, ?)
                """, title, type, startAt, endAt, signupDeadline, cancelLock, seasonNo, totalNo,
                type == 1 || type == 2 ? null : 0, status, includeGuests, deleted);
        return jdbc.queryForObject("SELECT id FROM team_match WHERE title = ?", Long.class, title);
    }

    private Long insertPlayer(String phone, String name, int type, int position, String skill) {
        String roleCode = type == 1 ? "PLAYER" : "GUEST";
        Long roleId = jdbc.queryForObject(
                "SELECT id FROM app_role WHERE team_id = 1 AND code = ?", Long.class, roleCode);
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 1)", phone);
        Long userId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
        int jersey = jdbc.queryForObject(
                "SELECT COALESCE(MAX(jersey), 800) + 1 FROM player WHERE team_id = 1",
                Integer.class);
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, type, position, jersey, skill)
                VALUES (1, ?, ?, ?, ?, ?, ?)
                """, userId, name, type, position, jersey, new BigDecimal(skill));
        return jdbc.queryForObject("SELECT id FROM player WHERE user_id = ?", Long.class, userId);
    }

    private void register(Long matchId, Long playerId, int type) {
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, ?, 0, NOW(3))
                """, matchId, playerId, type);
    }
}
