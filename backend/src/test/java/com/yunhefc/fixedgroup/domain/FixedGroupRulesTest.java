package com.yunhefc.fixedgroup.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.player.Position;
import org.junit.jupiter.api.Test;

import java.util.List;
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
        FixedGroupMember complete = member(1L, 10L, Position.DEFENDER,
                Position.MIDFIELDER, Position.FORWARD);
        FixedGroupMember missing = member(2L, 10L, Position.DEFENDER, null, null);
        FixedGroupMember duplicate = member(3L, 10L, Position.DEFENDER,
                Position.DEFENDER, Position.FORWARD);
        FixedGroupMember pool = member(4L, null, Position.DEFENDER, null, null);

        assertThat(FixedGroupRules.missingThreePositions(
                List.of(complete, missing, duplicate, pool)))
                .containsExactly(2L, 3L);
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

    private static FixedGroupMember member(long playerId, Long groupId, Position position,
                                           Position secondary, Position third) {
        FixedGroupMember member = new FixedGroupMember();
        member.setPlayerId(playerId);
        member.setGroupId(groupId);
        member.setPosition(position);
        member.setSecondaryPosition(secondary);
        member.setThirdPosition(third);
        return member;
    }
}
