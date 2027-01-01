package com.yunhefc.fixedgroup.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FixedGroupRulesTest {

    @Test
    void derivesGroupCountWithCapAndMinimum() {
        assertThat(FixedGroupRules.groupCount(8)).isEqualTo(2);
        assertThat(FixedGroupRules.groupCount(15)).isEqualTo(3);
        assertThat(FixedGroupRules.groupCount(32)).isEqualTo(8);
        assertThat(FixedGroupRules.groupCount(40)).isEqualTo(8);
        assertThatThrownBy(() -> FixedGroupRules.groupCount(7))
                .isInstanceOf(BusinessException.class)
                .satisfies(exception -> assertThat(((BusinessException) exception).errorCode())
                        .isEqualTo(ErrorCode.FIXED_GROUP_ROSTER_INVALID));
    }

    @Test
    void flagsFixedMembersWithIncompleteOrDuplicatePositions() {
        List<FixedGroupMembership> members = List.of(
                new FixedGroupMembership(1, 1L),
                new FixedGroupMembership(1, 2L),
                new FixedGroupMembership(1, 3L));
        Map<Long, FixedGroupPlayerStat> stats = Map.of(
                1L, stat(1L, 1, 2, 3),
                2L, stat(2L, 1, null, null),
                3L, stat(3L, 1, 1, 3));

        assertThat(FixedGroupRules.missingThreePositions(members, stats))
                .containsExactly(2L, 3L);
    }

    @Test
    void publishRequiresFirstPositionOnlyAndDistinctOptionalPositions() {
        List<FixedGroupMembership> members = List.of(
                new FixedGroupMembership(1, 1L),
                new FixedGroupMembership(1, 2L),
                new FixedGroupMembership(1, 3L),
                new FixedGroupMembership(1, 4L),
                new FixedGroupMembership(1, 5L),
                new FixedGroupMembership(2, 6L));
        Map<Long, FixedGroupPlayerStat> stats = Map.of(
                1L, stat(1L, 1, null, null),
                2L, stat(2L, 1, 2, null),
                3L, stat(3L, 1, null, 3),
                4L, stat(4L, 1, 1, 2),
                5L, stat(5L, 1, 2, 2),
                6L, stat(6L, 1, 1, 2));

        assertThat(FixedGroupRules.invalidPositions(members, stats))
                .containsExactly(4L, 5L, 6L);
        assertThat(FixedGroupRules.hasValidPositions(null, null, null)).isFalse();
        assertThat(FixedGroupRules.hasValidPositions(4, null, null)).isFalse();
        assertThat(FixedGroupRules.hasValidPositions(1, 4, null)).isFalse();
        assertThat(FixedGroupRules.hasValidPositions(1, null, null)).isTrue();
        assertThat(FixedGroupRules.hasValidPositions(1, 2, null)).isTrue();
        assertThat(FixedGroupRules.hasValidPositions(1, null, 3)).isTrue();
        assertThat(FixedGroupRules.hasValidPositions(1, null, 1)).isFalse();
        assertThat(FixedGroupRules.hasValidPositions(1, 2, 3)).isTrue();
        assertThat(FixedGroupRules.hasValidPositions(1, 2, 1)).isFalse();
    }

    @Test
    void nullFirstPositionCountsAsIncompleteInsteadOfThrowing() {
        assertThat(FixedGroupRules.hasCompleteThreePositions(null, 2, 3)).isFalse();
        assertThat(FixedGroupRules.hasCompleteThreePositions(1, null, 3)).isFalse();
        assertThat(FixedGroupRules.hasCompleteThreePositions(1, 2, 3)).isTrue();
    }

    @Test
    void adjustmentMustUseContinuousGroupNumbersAndCoverEveryMember() {
        Set<Long> members = Set.of(1L, 2L, 3L, 4L);

        assertThatThrownBy(() -> FixedGroupRules.validateAdjustment(
                List.of(new FixedGroupAssignment(1, List.of(1L, 2L)),
                        new FixedGroupAssignment(3, List.of(3L, 4L))),
                List.of(), members, 2))
                .isInstanceOf(BusinessException.class)
                .satisfies(exception -> assertThat(((BusinessException) exception).errorCode())
                        .isEqualTo(ErrorCode.FIXED_GROUP_ROSTER_INVALID));

        assertThatThrownBy(() -> FixedGroupRules.validateAdjustment(
                List.of(new FixedGroupAssignment(1, List.of(1L, 2L)),
                        new FixedGroupAssignment(2, List.of(2L, 3L))),
                List.of(4L), members, 2))
                .isInstanceOf(BusinessException.class);

        assertThatThrownBy(() -> FixedGroupRules.validateAdjustment(
                List.of(new FixedGroupAssignment(1, List.of(1L, 2L)),
                        new FixedGroupAssignment(2, List.of(3L, 99L))),
                List.of(), members, 2))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void adjustmentAcceptsFullCoverage() {
        Set<Long> members = Set.of(1L, 2L, 3L, 4L);

        FixedGroupRules.validateAdjustment(
                List.of(new FixedGroupAssignment(1, List.of(1L, 2L)),
                        new FixedGroupAssignment(2, List.of(3L))),
                List.of(4L), members, 2);
    }

    private static FixedGroupPlayerStat stat(long playerId, int position,
                                             Integer secondary, Integer third) {
        return new FixedGroupPlayerStat(playerId, 0, 0, BigDecimal.ZERO,
                new BigDecimal("3.00"), null, 0, 0, position, secondary, third);
    }
}
