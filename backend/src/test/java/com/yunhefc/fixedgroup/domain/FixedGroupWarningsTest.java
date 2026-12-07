package com.yunhefc.fixedgroup.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FixedGroupWarningsTest {

    @Test
    void reportsGroupSizeAndMissingOutfieldPositions() {
        List<FixedGroupMembership> members = List.of(
                membership(1, 1L), membership(1, 2L), membership(1, 3L));
        Map<Long, FixedGroupPlayerStat> stats = Map.of(
                1L, stat(1L, 1, 2, 3),
                2L, stat(2L, 1, 2, 3),
                3L, stat(3L, 1, 2, 3));

        List<String> warnings = FixedGroupWarnings.compute(1, members, stats, Map.of());

        assertThat(warnings).containsExactly(
                "一组人数为 3 人（应为 4 人）",
                "一组缺少中场、前锋");
    }

    @Test
    void reportsEmptyGroupEvenWithoutMemberships() {
        List<FixedGroupMembership> members = List.of(
                membership(1, 1L), membership(1, 2L), membership(1, 3L), membership(1, 4L));
        Map<Long, FixedGroupPlayerStat> stats = Map.of(
                1L, stat(1L, 1, 2, 3),
                2L, stat(2L, 2, 1, 3),
                3L, stat(3L, 3, 2, 1),
                4L, stat(4L, 1, 2, 3));

        List<String> warnings = FixedGroupWarnings.compute(2, members, stats, Map.of());

        assertThat(warnings).containsExactly(
                "二组人数为 0 人（应为 4 人）",
                "二组缺少后卫、中场、前锋");
    }

    @Test
    void listsPlayersWithoutFullThreePositions() {
        List<FixedGroupMembership> members = List.of(
                membership(1, 1L), membership(1, 2L), membership(1, 3L), membership(1, 4L));
        Map<Long, FixedGroupPlayerStat> stats = Map.of(
                1L, stat(1L, 1, null, 3),
                2L, stat(2L, 2, 1, 3),
                3L, stat(3L, 3, 2, 1),
                4L, stat(4L, 1, 2, 3));

        List<String> warnings = FixedGroupWarnings.compute(1, members, stats,
                Map.of(1L, "张三", 2L, "李四"));

        assertThat(warnings).contains("三级位置未齐：张三");
    }

    @Test
    void hardTargetCountsFirstPositionOnly() {
        List<FixedGroupMembership> members = List.of(
                membership(1, 1L), membership(1, 2L), membership(1, 3L), membership(1, 4L));
        // 第一位置只有后卫/中场；第二位置含前锋，但第二/第三位置只用于比赛补位，不计入组内硬目标。
        Map<Long, FixedGroupPlayerStat> stats = Map.of(
                1L, stat(1L, 1, 3, 2),
                2L, stat(2L, 1, 3, 2),
                3L, stat(3L, 2, 3, 1),
                4L, stat(4L, 2, 3, 1));

        assertThat(FixedGroupWarnings.compute(1, members, stats, Map.of()))
                .contains("一组缺少前锋");
    }

    @Test
    void neverWarnsAboutGoalkeepers() {
        List<FixedGroupMembership> members = List.of(
                membership(1, 1L), membership(1, 2L), membership(1, 3L), membership(1, 4L));
        Map<Long, FixedGroupPlayerStat> stats = Map.of(
                1L, stat(1L, 0, 1, 2),
                2L, stat(2L, 0, 1, 2),
                3L, stat(3L, 0, 1, 2),
                4L, stat(4L, 0, 1, 2));

        assertThat(FixedGroupWarnings.compute(1, members, stats, Map.of()))
                .noneMatch(warning -> warning.contains("门将"));
    }

    private static FixedGroupMembership membership(int groupNo, Long playerId) {
        return new FixedGroupMembership(groupNo, playerId);
    }

    private static FixedGroupPlayerStat stat(long playerId, int position,
                                             Integer secondary, Integer third) {
        return new FixedGroupPlayerStat(playerId, 0, 0, BigDecimal.ZERO,
                new BigDecimal("3.00"), null, 0, 0, position, secondary, third);
    }
}
