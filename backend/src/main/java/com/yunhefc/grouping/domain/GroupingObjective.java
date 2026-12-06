package com.yunhefc.grouping.domain;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 分组目标元组，按字典序最小化。
 *
 * <p>默认策略：缺门将 → 人数差 >1 → 总分差 → 外场位置差；
 * 位置均衡策略：缺门将 → 人数差 >1 → 位置差（含门将）→ 总分差。
 */
public record GroupingObjective(
        boolean missingGoalkeeper,
        boolean countGap,
        BigDecimal scoreGap,
        int positionGap) implements Comparable<GroupingObjective> {

    private static final int GOALKEEPER = 0;
    private static final int MAX_POSITION = 3;

    public static GroupingObjective evaluate(List<AssignedPlayer> teamA,
                                             List<AssignedPlayer> teamB,
                                             int goalkeeperPool) {
        Map<Long, Integer> positions = new HashMap<>();
        teamA.forEach(player -> positions.put(player.candidate().playerId(),
                player.candidate().position()));
        teamB.forEach(player -> positions.put(player.candidate().playerId(),
                player.candidate().position()));
        return evaluate(teamA, teamB, goalkeeperPool, positions,
                GroupingStrategy.STAR_BALANCED);
    }

    public static GroupingObjective evaluate(List<AssignedPlayer> teamA,
                                             List<AssignedPlayer> teamB,
                                             int goalkeeperPool,
                                             Map<Long, Integer> positions,
                                             GroupingStrategy strategy) {
        long teamGoalkeepersA = countPosition(teamA, GOALKEEPER, positions);
        long teamGoalkeepersB = countPosition(teamB, GOALKEEPER, positions);
        boolean missingGoalkeeper = goalkeeperPool >= 2
                && (teamGoalkeepersA == 0 || teamGoalkeepersB == 0);
        boolean countGap = Math.abs(teamA.size() - teamB.size()) > 1;
        BigDecimal scoreGap = sumFinal(teamA).subtract(sumFinal(teamB)).abs();
        int firstPosition = strategy == GroupingStrategy.POSITION_BALANCED ? 0 : 1;
        int positionGap = 0;
        for (int position = firstPosition; position <= MAX_POSITION; position++) {
            positionGap += Math.abs(countPosition(teamA, position, positions)
                    - countPosition(teamB, position, positions));
        }
        return new GroupingObjective(missingGoalkeeper, countGap, scoreGap, positionGap);
    }

    /**
     * 按策略比较目标：位置均衡策略把位置差放在总分差之前。
     */
    public static int compare(GroupingObjective left, GroupingObjective right,
                              GroupingStrategy strategy) {
        int byGoalkeeper = Boolean.compare(left.missingGoalkeeper, right.missingGoalkeeper);
        if (byGoalkeeper != 0) {
            return byGoalkeeper;
        }
        int byCount = Boolean.compare(left.countGap, right.countGap);
        if (byCount != 0) {
            return byCount;
        }
        if (strategy == GroupingStrategy.POSITION_BALANCED) {
            int byPosition = Integer.compare(left.positionGap, right.positionGap);
            if (byPosition != 0) {
                return byPosition;
            }
            return left.scoreGap.compareTo(right.scoreGap);
        }
        int byScore = left.scoreGap.compareTo(right.scoreGap);
        if (byScore != 0) {
            return byScore;
        }
        return Integer.compare(left.positionGap, right.positionGap);
    }

    public static BigDecimal sumFinal(List<AssignedPlayer> team) {
        return team.stream()
                .map(player -> player.score().finalScore())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static long countPosition(List<AssignedPlayer> team,
                                      int position,
                                      Map<Long, Integer> positions) {
        return team.stream()
                .filter(player -> Objects.equals(positionOf(player, positions), position))
                .count();
    }

    private static int positionOf(AssignedPlayer player, Map<Long, Integer> positions) {
        return positions.getOrDefault(player.candidate().playerId(),
                player.candidate().position());
    }

    @Override
    public int compareTo(GroupingObjective other) {
        return compare(this, other, GroupingStrategy.STAR_BALANCED);
    }
}
