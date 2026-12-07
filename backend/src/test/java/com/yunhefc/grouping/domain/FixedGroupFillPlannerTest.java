package com.yunhefc.grouping.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FixedGroupFillPlannerTest {

    private static final int DEFENDER = 1;
    private static final int MIDFIELDER = 2;
    private static final int FORWARD = 3;

    @Test
    void noAbsenceMeansNoFill() {
        List<FixedGroupFillPlanner.Member> side = List.of(
                member(1, 1, DEFENDER), member(2, 2, MIDFIELDER), member(3, 3, FORWARD));

        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                side, side, 3, 3, List.of(member(9, 9, DEFENDER)));

        assertThat(selection.sideA()).containsExactly(1L, 2L, 3L);
        assertThat(selection.sideB()).containsExactly(1L, 2L, 3L);
        assertThat(selection.fills()).isEmpty();
    }

    @Test
    void fillsMissingOutfieldPositionFirst() {
        // A 侧缺前锋；机动池有后卫（排名更高）与前锋。
        List<FixedGroupFillPlanner.Member> sideA = List.of(
                member(1, 1, DEFENDER), member(2, 2, MIDFIELDER));
        List<FixedGroupFillPlanner.Member> pool = List.of(
                member(11, 11, DEFENDER), member(12, 12, FORWARD));

        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                sideA, List.of(), 3, 0, pool);

        assertThat(selection.fills()).hasSize(1);
        assertThat(selection.fills().get(0).playerId()).isEqualTo(12L);
        assertThat(selection.fills().get(0).reason())
                .isEqualTo(FixedGroupFillPlanner.POSITION_MATCH);
        assertThat(selection.sideA()).containsExactly(1L, 2L, 12L);
    }

    @Test
    void secondaryPositionCountsAsPositionMatch() {
        List<FixedGroupFillPlanner.Member> sideA = List.of(
                member(1, 1, DEFENDER), member(2, 2, MIDFIELDER));
        // 11 号第一位置为后卫、第二位置为前锋。
        FixedGroupFillPlanner.Member secondaryForward = new FixedGroupFillPlanner.Member(
                11L, 11, DEFENDER, FORWARD, null);
        List<FixedGroupFillPlanner.Member> pool = List.of(secondaryForward);

        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                sideA, List.of(), 3, 0, List.of(secondaryForward));

        assertThat(selection.fills()).singleElement().satisfies(fill -> {
            assertThat(fill.playerId()).isEqualTo(11L);
            assertThat(fill.reason()).isEqualTo(FixedGroupFillPlanner.POSITION_MATCH);
        });
    }

    @Test
    void goalkeeperNeverCountsAsPositionMatch() {
        List<FixedGroupFillPlanner.Member> sideA = List.of(
                member(1, 1, DEFENDER), member(2, 2, MIDFIELDER), member(3, 3, FORWARD));
        List<FixedGroupFillPlanner.Member> pool = List.of(member(11, 11, 0));

        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                sideA, List.of(), 4, 0, pool);

        assertThat(selection.fills()).singleElement().satisfies(fill ->
                assertThat(fill.reason()).isEqualTo(FixedGroupFillPlanner.LEAST_FILLED));
    }

    @Test
    void leastFilledThenRankDecidesWhenPositionsAreCovered() {
        List<FixedGroupFillPlanner.Member> sideA = List.of(
                member(1, 1, DEFENDER), member(2, 2, MIDFIELDER), member(3, 3, FORWARD));
        List<FixedGroupFillPlanner.Member> sideB = sideA;
        List<FixedGroupFillPlanner.Member> pool = new ArrayList<>(List.of(
                member(11, 5, DEFENDER), member(12, 9, MIDFIELDER)));

        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                sideA, sideB, 4, 4, pool);

        // A 先取排名更前的 11；B 再取 12，不会重复使用同一人。
        assertThat(selection.fills()).extracting(FixedGroupFillPlanner.Fill::playerId)
                .containsExactly(11L, 12L);
        assertThat(selection.fills()).allSatisfy(fill ->
                assertThat(fill.reason()).isEqualTo(FixedGroupFillPlanner.LEAST_FILLED));
    }

    @Test
    void poolExhaustionStopsFilling() {
        List<FixedGroupFillPlanner.Member> sideA = List.of(member(1, 1, DEFENDER));

        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                sideA, List.of(), 8, 0, List.of());

        assertThat(selection.sideA()).containsExactly(1L);
        assertThat(selection.fills()).isEmpty();
    }

    private static FixedGroupFillPlanner.Member member(long id, int rankNo, int position) {
        return new FixedGroupFillPlanner.Member(id, rankNo, position, null, null);
    }
}
