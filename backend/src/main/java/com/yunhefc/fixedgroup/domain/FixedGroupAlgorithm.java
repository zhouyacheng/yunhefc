package com.yunhefc.fixedgroup.domain;

import com.yunhefc.contracts.player.Position;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * 季度固定小组生成算法（GROUP-17/18）：按排名蛇形分入固定组，再做局部搜索。
 *
 * <p>规模由 {@link FixedGroupRules#groupCount(int)} 推导：前 {@code 组数 × 4} 名进入固定组，
 * 其余排名球员进入机动池。初值严格按排名序列蛇形；局部搜索出现多个同质量的最优交换时，
 * 用落库种子随机挑选一次，从而让重新生成在名单无并列时也可能变化。
 * 同一种子 + 同一排名输入必然得到同一结果。
 *
 * <p>局部搜索以字典序目标做跨组等额交换，直到不存在严格更优交换：
 * 位置缺口（每组 ≥1 后卫 + 1 中场 + 1 前锋）→ 出勤极差 → 实力极差。
 * 门将不参与每组硬目标，因此不产生门将缺口。
 *
 * <p>本类是纯领域算法：不写库、不依赖 Spring、不校验权限与周期状态。
 */
public final class FixedGroupAlgorithm {

    private static final int DEFENDER = Position.DEFENDER.code();
    private static final int MIDFIELDER = Position.MIDFIELDER.code();
    private static final int FORWARD = Position.FORWARD.code();
    private static final int MIN_ROUNDS = 20;

    private FixedGroupAlgorithm() {
    }

    public static FixedGroupDraft assign(List<FixedGroupRankedPlayer> ranking, long seed) {
        int groupCount = FixedGroupRules.groupCount(ranking.size());
        List<FixedGroupRankedPlayer> ordered = new ArrayList<>(ranking);
        ordered.sort(Comparator.comparingInt(FixedGroupRankedPlayer::rankNo));

        int fixedSize = groupCount * FixedGroupRules.GROUP_SIZE;
        Map<Long, FixedGroupPlayerStat> stats = new HashMap<>();
        ordered.forEach(player -> stats.put(player.player().playerId(), player.player()));

        List<List<FixedGroupRankedPlayer>> groups = snake(ordered.subList(0, fixedSize), groupCount);
        localSearch(groups, stats, new SplittableRandom(seed));
        groups.forEach(group -> group.sort(Comparator.comparingInt(FixedGroupRankedPlayer::rankNo)));

        List<FixedGroupDraft.FixedGroupDraftGroup> draftGroups = new ArrayList<>();
        for (int index = 0; index < groups.size(); index++) {
            draftGroups.add(new FixedGroupDraft.FixedGroupDraftGroup(index + 1,
                    groups.get(index).stream()
                            .map(player -> player.player().playerId())
                            .toList()));
        }
        List<Long> pool = ordered.subList(fixedSize, ordered.size()).stream()
                .map(player -> player.player().playerId())
                .toList();
        return new FixedGroupDraft(groupCount, List.copyOf(draftGroups), pool);
    }

    /** 蛇形：第 1 名进一组、第 2 名进二组……到末尾后反向，保证每组各取一段排名。 */
    private static List<List<FixedGroupRankedPlayer>> snake(List<FixedGroupRankedPlayer> ranked,
                                                            int groupCount) {
        List<List<FixedGroupRankedPlayer>> groups = new ArrayList<>(groupCount);
        for (int index = 0; index < groupCount; index++) {
            groups.add(new ArrayList<>());
        }
        for (int index = 0; index < ranked.size(); index++) {
            int row = index / groupCount;
            int offset = index % groupCount;
            int groupIndex = row % 2 == 0 ? offset : groupCount - 1 - offset;
            groups.get(groupIndex).add(ranked.get(index));
        }
        return groups;
    }

    /**
     * best-improvement：每轮遍历全部跨组球员对，只接受使目标字典序严格变小的交换；
     * 不接受等值交换，避免平台期来回互换。若同一目标值出现多个最优交换，
     * 用种子随机选一个，使不同种子在无并列名单上也可能收敛到不同分组。
     * 轮数上限仅作防御。
     */
    private static void localSearch(List<List<FixedGroupRankedPlayer>> groups,
                                    Map<Long, FixedGroupPlayerStat> stats,
                                    SplittableRandom random) {
        groups.forEach(group -> group.sort(Comparator.comparingInt(FixedGroupRankedPlayer::rankNo)));
        int total = groups.size() * FixedGroupRules.GROUP_SIZE;
        int rounds = Math.max(MIN_ROUNDS, total * total);
        Objective current = evaluate(groups, stats);
        for (int round = 0; round < rounds; round++) {
            Objective best = current;
            List<Swap> bestSwaps = new ArrayList<>();
            for (int left = 0; left < groups.size(); left++) {
                for (int right = left + 1; right < groups.size(); right++) {
                    List<FixedGroupRankedPlayer> leftGroup = groups.get(left);
                    List<FixedGroupRankedPlayer> rightGroup = groups.get(right);
                    for (int leftIndex = 0; leftIndex < leftGroup.size(); leftIndex++) {
                        for (int rightIndex = 0; rightIndex < rightGroup.size(); rightIndex++) {
                            FixedGroupRankedPlayer fromLeft = leftGroup.get(leftIndex);
                            FixedGroupRankedPlayer fromRight = rightGroup.get(rightIndex);
                            leftGroup.set(leftIndex, fromRight);
                            rightGroup.set(rightIndex, fromLeft);
                            Objective candidate = evaluate(groups, stats);
                            leftGroup.set(leftIndex, fromLeft);
                            rightGroup.set(rightIndex, fromRight);
                            int byObjective = candidate.compareTo(best);
                            if (byObjective < 0) {
                                best = candidate;
                                bestSwaps.clear();
                                bestSwaps.add(new Swap(left, leftIndex, right, rightIndex));
                            } else if (byObjective == 0 && candidate.compareTo(current) < 0) {
                                bestSwaps.add(new Swap(left, leftIndex, right, rightIndex));
                            }
                        }
                    }
                }
            }
            if (bestSwaps.isEmpty()) {
                return;
            }
            Swap chosen = bestSwaps.get(random.nextInt(bestSwaps.size()));
            List<FixedGroupRankedPlayer> leftGroup = groups.get(chosen.left());
            List<FixedGroupRankedPlayer> rightGroup = groups.get(chosen.right());
            FixedGroupRankedPlayer moved = leftGroup.get(chosen.leftIndex());
            leftGroup.set(chosen.leftIndex(), rightGroup.get(chosen.rightIndex()));
            rightGroup.set(chosen.rightIndex(), moved);
            groups.forEach(group -> group.sort(Comparator.comparingInt(FixedGroupRankedPlayer::rankNo)));
            current = best;
        }
    }

    private record Swap(int left, int leftIndex, int right, int rightIndex) {
    }

    private static Objective evaluate(List<List<FixedGroupRankedPlayer>> groups,
                                      Map<Long, FixedGroupPlayerStat> stats) {
        int positionGaps = 0;
        BigDecimal minAttendance = null;
        BigDecimal maxAttendance = null;
        BigDecimal minStar = null;
        BigDecimal maxStar = null;
        for (List<FixedGroupRankedPlayer> group : groups) {
            boolean defender = false;
            boolean midfielder = false;
            boolean forward = false;
            BigDecimal attendance = BigDecimal.ZERO;
            BigDecimal star = BigDecimal.ZERO;
            for (FixedGroupRankedPlayer player : group) {
                FixedGroupPlayerStat stat = stats.get(player.player().playerId());
                if (stat == null) {
                    continue;
                }
                if (stat.position() == DEFENDER) {
                    defender = true;
                } else if (stat.position() == MIDFIELDER) {
                    midfielder = true;
                } else if (stat.position() == FORWARD) {
                    forward = true;
                }
                attendance = attendance.add(stat.attendanceRate());
                star = star.add(stat.star());
            }
            if (!defender) {
                positionGaps++;
            }
            if (!midfielder) {
                positionGaps++;
            }
            if (!forward) {
                positionGaps++;
            }
            minAttendance = min(minAttendance, attendance);
            maxAttendance = max(maxAttendance, attendance);
            minStar = min(minStar, star);
            maxStar = max(maxStar, star);
        }
        return new Objective(positionGaps,
                spread(minAttendance, maxAttendance), spread(minStar, maxStar));
    }

    private static BigDecimal min(BigDecimal current, BigDecimal value) {
        return current == null || value.compareTo(current) < 0 ? value : current;
    }

    private static BigDecimal max(BigDecimal current, BigDecimal value) {
        return current == null || value.compareTo(current) > 0 ? value : current;
    }

    private static BigDecimal spread(BigDecimal min, BigDecimal max) {
        return min == null || max == null ? BigDecimal.ZERO : max.subtract(min);
    }

    /** 字典序：位置缺口 → 出勤极差 → 实力极差。 */
    private record Objective(int positionGaps, BigDecimal attendanceSpread, BigDecimal starSpread)
            implements Comparable<Objective> {

        @Override
        public int compareTo(Objective other) {
            int byGaps = Integer.compare(positionGaps, other.positionGaps);
            if (byGaps != 0) {
                return byGaps;
            }
            int byAttendance = attendanceSpread.compareTo(other.attendanceSpread);
            if (byAttendance != 0) {
                return byAttendance;
            }
            return starSpread.compareTo(other.starSpread);
        }
    }
}
