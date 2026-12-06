package com.yunhefc.grouping.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GroupingPositionsTest {

    private static final int GOALKEEPER = 0;
    private static final int DEFENDER = 1;
    private static final int MIDFIELDER = 2;
    private static final int FORWARD = 3;

    @Test
    void starBalancedUsesPrimaryPositions() {
        List<GroupingCandidate> players = List.of(
                player(1L, GOALKEEPER, null, null),
                player(2L, DEFENDER, GOALKEEPER, null));

        Map<Long, Integer> effective = GroupingPositions.effective(
                players, GroupingStrategy.STAR_BALANCED);

        assertThat(effective).containsEntry(1L, GOALKEEPER).containsEntry(2L, DEFENDER);
    }

    @Test
    void positionBalancedCoversGoalkeeperFromSecondaryPosition() {
        List<GroupingCandidate> players = List.of(
                player(1L, GOALKEEPER, null, null),
                player(2L, DEFENDER, GOALKEEPER, null),
                player(3L, DEFENDER, null, null),
                player(4L, DEFENDER, null, null));

        Map<Long, Integer> effective = GroupingPositions.effective(
                players, GroupingStrategy.POSITION_BALANCED);

        assertThat(effective.get(2L)).isEqualTo(GOALKEEPER);
        assertThat(effective.get(3L)).isEqualTo(DEFENDER);
        assertThat(effective.get(4L)).isEqualTo(DEFENDER);
    }

    @Test
    void positionBalancedPrefersSecondaryOverThirdPosition() {
        List<GroupingCandidate> players = List.of(
                player(1L, GOALKEEPER, null, null),
                player(2L, DEFENDER, null, GOALKEEPER),
                player(3L, DEFENDER, GOALKEEPER, null),
                player(4L, DEFENDER, null, null));

        Map<Long, Integer> effective = GroupingPositions.effective(
                players, GroupingStrategy.POSITION_BALANCED);

        assertThat(effective.get(3L)).isEqualTo(GOALKEEPER);
        assertThat(effective.get(2L)).isEqualTo(DEFENDER);
    }

    @Test
    void positionBalancedDoesNotDrainPositionThatWouldFallBelowTwo() {
        List<GroupingCandidate> players = List.of(
                player(1L, GOALKEEPER, null, null),
                player(2L, DEFENDER, GOALKEEPER, null),
                player(3L, DEFENDER, GOALKEEPER, null));

        Map<Long, Integer> effective = GroupingPositions.effective(
                players, GroupingStrategy.POSITION_BALANCED);

        assertThat(effective.get(2L)).isEqualTo(DEFENDER);
        assertThat(effective.get(3L)).isEqualTo(DEFENDER);
    }

    @Test
    void positionBalancedUsesPlayerIdAsTieBreak() {
        List<GroupingCandidate> players = List.of(
                player(1L, GOALKEEPER, null, null),
                player(3L, DEFENDER, GOALKEEPER, null),
                player(2L, DEFENDER, GOALKEEPER, null),
                player(4L, DEFENDER, null, null));

        Map<Long, Integer> effective = GroupingPositions.effective(
                players, GroupingStrategy.POSITION_BALANCED);

        assertThat(effective.get(2L)).isEqualTo(GOALKEEPER);
        assertThat(effective.get(3L)).isEqualTo(DEFENDER);
    }

    @Test
    void positionBalancedMovesEachPlayerAtMostOnce() {
        List<GroupingCandidate> players = List.of(
                player(1L, DEFENDER, GOALKEEPER, MIDFIELDER),
                player(2L, DEFENDER, GOALKEEPER, null),
                player(3L, DEFENDER, null, null));

        Map<Long, Integer> effective = GroupingPositions.effective(
                players, GroupingStrategy.POSITION_BALANCED);

        // 1 号先补门将；中场仍无人可补（每人只改派一次），停在中场不足。
        assertThat(effective.get(1L)).isEqualTo(GOALKEEPER);
        assertThat(effective.get(2L)).isEqualTo(DEFENDER);
    }

    @Test
    void positionBalancedIgnoresInputOrder() {
        List<GroupingCandidate> ordered = List.of(
                player(1L, GOALKEEPER, null, null),
                player(2L, DEFENDER, GOALKEEPER, null),
                player(3L, DEFENDER, null, null),
                player(4L, DEFENDER, null, null));
        List<GroupingCandidate> shuffled = List.of(ordered.get(3), ordered.get(1), ordered.get(0),
                ordered.get(2));

        assertThat(GroupingPositions.effective(shuffled, GroupingStrategy.POSITION_BALANCED))
                .isEqualTo(GroupingPositions.effective(ordered, GroupingStrategy.POSITION_BALANCED));
    }

    private static GroupingCandidate player(Long id, int position, Integer secondary, Integer third) {
        return new GroupingCandidate(id, "球员" + id, id.intValue(), position,
                new BigDecimal("3.00"), secondary, third);
    }
}
