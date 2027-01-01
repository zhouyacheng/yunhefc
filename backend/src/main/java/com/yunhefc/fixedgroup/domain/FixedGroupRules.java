package com.yunhefc.fixedgroup.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.player.Position;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 固定小组名单规则：规模推导、发布前置与草稿调整校验（GROUP-15/19、04 §8.1）。
 *
 * <p>不含随机与排序逻辑；所有不满足规则的输入统一返回 {@code FIXED_GROUP_ROSTER_INVALID}。
 */
public final class FixedGroupRules {

    public static final int GROUP_SIZE = 4;
    public static final int MAX_FIXED_PLAYERS = 32;
    public static final int MAX_GROUPS = 8;
    public static final int MIN_GROUPS = 2;

    private FixedGroupRules() {
    }

    /**
     * 组数 = {@code min(8, floor(在册/4))}；不足 2 组（少于 8 人）拒绝生成。
     */
    public static int groupCount(int rosterSize) {
        if (rosterSize < MIN_GROUPS * GROUP_SIZE) {
            throw invalid("在册正式球员不足 8 人，无法生成固定小组");
        }
        int fixed = Math.min(MAX_FIXED_PLAYERS, rosterSize / GROUP_SIZE * GROUP_SIZE);
        return fixed / GROUP_SIZE;
    }

    /**
     * 发布前置：固定组成员第一位置必填，第二/第三位置选填，填写时三者互不相同
     * （缺少第二或第三位置不阻断，第三位置不以第二位置为前提）；返回不满足球员 ID（升序）。
     * 机动池成员不校验。
     */
    public static List<Long> invalidPositions(List<FixedGroupMembership> fixedMembers,
                                              Map<Long, FixedGroupPlayerStat> stats) {
        return invalidPositionsMatching(fixedMembers, stats,
                stat -> !stat.hasValidPositions());
    }

    /**
     * 第一位置必填；第二/第三位置选填，填写时三者互不相同（第三位置不以第二位置为前提）。
     */
    public static boolean hasValidPositions(Integer position, Integer secondary, Integer third) {
        if (!isPositionCode(position)) {
            return false;
        }
        if (secondary != null && (!isPositionCode(secondary) || secondary.equals(position))) {
            return false;
        }
        return third == null || (isPositionCode(third)
                && !third.equals(position) && !third.equals(secondary));
    }

    /**
     * 三级位置齐全且互不相同（仅用于生成提醒，不阻断公示）。
     */
    public static List<Long> missingThreePositions(List<FixedGroupMembership> fixedMembers,
                                                   Map<Long, FixedGroupPlayerStat> stats) {
        return invalidPositionsMatching(fixedMembers, stats,
                stat -> !stat.hasCompleteThreePositions());
    }

    private static List<Long> invalidPositionsMatching(List<FixedGroupMembership> fixedMembers,
                                                       Map<Long, FixedGroupPlayerStat> stats,
                                                       Predicate<FixedGroupPlayerStat> invalid) {
        return fixedMembers.stream()
                .filter(member -> {
                    FixedGroupPlayerStat stat = stats.get(member.playerId());
                    return stat == null || invalid.test(stat);
                })
                .map(FixedGroupMembership::playerId)
                .distinct()
                .sorted()
                .toList();
    }

    /**
     * 三级位置齐全且互不相同；统计快照与成员行共用同一口径。
     */
    public static boolean hasCompleteThreePositions(Integer position, Integer secondary,
                                                    Integer third) {
        if (position == null || secondary == null || third == null) {
            return false;
        }
        Set<Integer> codes = new HashSet<>();
        codes.add(position);
        codes.add(secondary);
        codes.add(third);
        return codes.size() == 3;
    }

    public static boolean hasCompleteThreePositions(FixedGroupPlayerStat stat) {
        return hasCompleteThreePositions(stat.position(), stat.secondaryPosition(),
                stat.thirdPosition());
    }

    /**
     * 草稿调整：组号 1–N 各出现一次；固定组与机动池的球员并集恰好覆盖周期全部成员，无重复、无未知。
     */
    public static void validateAdjustment(List<FixedGroupAssignment> groups,
                                          List<Long> pool,
                                          Set<Long> memberIds,
                                          int groupCount) {
        Set<Integer> seenGroupNos = new HashSet<>();
        for (FixedGroupAssignment group : groups) {
            int groupNo = group.groupNo();
            if (groupNo < 1 || groupNo > groupCount) {
                throw invalid("组号必须为 1–" + groupCount + " 连续");
            }
            if (!seenGroupNos.add(groupNo)) {
                throw invalid("组号重复：" + groupNo);
            }
        }
        if (seenGroupNos.size() != groupCount) {
            throw invalid("组号必须为 1–" + groupCount + " 连续");
        }

        Set<Long> seenPlayers = new HashSet<>();
        for (FixedGroupAssignment group : groups) {
            collectPlayers(group.playerIds(), memberIds, seenPlayers);
        }
        collectPlayers(pool, memberIds, seenPlayers);
        if (seenPlayers.size() != memberIds.size()) {
            throw invalid("调整方案必须覆盖全部固定小组成员与机动池");
        }
    }

    private static void collectPlayers(List<Long> playerIds, Set<Long> memberIds, Set<Long> seen) {
        for (Long playerId : playerIds) {
            if (playerId == null || !memberIds.contains(playerId)) {
                throw invalid("调整方案包含未知球员");
            }
            if (!seen.add(playerId)) {
                throw invalid("调整方案存在重复球员");
            }
        }
    }

    private static final Set<Integer> POSITION_CODES = Arrays.stream(Position.values())
            .map(Position::code)
            .collect(Collectors.toUnmodifiableSet());

    private static boolean isPositionCode(Integer code) {
        return code != null && POSITION_CODES.contains(code);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.FIXED_GROUP_ROSTER_INVALID, message);
    }
}
