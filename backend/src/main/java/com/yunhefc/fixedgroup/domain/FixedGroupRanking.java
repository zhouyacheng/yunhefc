package com.yunhefc.fixedgroup.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * 季度排名（GROUP-16）：季度出场数（考勤到场次数）→ 出勤率 → 星级 → 胜率 → 进球+助攻 → 进球数降序。
 *
 * <p>季度出场数与出勤率分子同源；P-229 后新周期分母统一，两者排序等价，仍将出场数列为首要键
 * 以显式表达权重，并对分母不同的历史快照按原始到场次数优先。
 *
 * <p>胜率为空按 0 参与排序；进球+助攻合计相同再比进球。以上仍完全并列时，
 * 以落库种子驱动的随机数决定先后，保证同一输入 + 同一种子结果稳定。
 */
public final class FixedGroupRanking {

    private static final Comparator<FixedGroupPlayerStat> ORDER = (left, right) -> {
        int byAttendanceCount = Integer.compare(
                right.attendancePresent(), left.attendancePresent());
        if (byAttendanceCount != 0) {
            return byAttendanceCount;
        }
        int byAttendance = right.attendanceRate().compareTo(left.attendanceRate());
        if (byAttendance != 0) {
            return byAttendance;
        }
        int byStar = right.star().compareTo(left.star());
        if (byStar != 0) {
            return byStar;
        }
        int byWinRate = winRateOrZero(right).compareTo(winRateOrZero(left));
        if (byWinRate != 0) {
            return byWinRate;
        }
        int byGoalsAssists = Integer.compare(right.goalsPlusAssists(), left.goalsPlusAssists());
        if (byGoalsAssists != 0) {
            return byGoalsAssists;
        }
        return Integer.compare(right.goals(), left.goals());
    };

    private FixedGroupRanking() {
    }

    public static List<FixedGroupRankedPlayer> rank(List<FixedGroupPlayerStat> players, long seed) {
        List<FixedGroupPlayerStat> ordered = new ArrayList<>(players);
        // 先按球员 ID 归一化，保证输入顺序不影响并列抽签的抽取序列。
        ordered.sort(Comparator.comparing(FixedGroupPlayerStat::playerId));
        ordered.sort(ORDER);

        SplittableRandom random = new SplittableRandom(seed);
        List<FixedGroupRankedPlayer> ranked = new ArrayList<>(ordered.size());
        int index = 0;
        while (index < ordered.size()) {
            int end = index + 1;
            while (end < ordered.size() && ORDER.compare(ordered.get(index), ordered.get(end)) == 0) {
                end++;
            }
            List<FixedGroupPlayerStat> tied = new ArrayList<>(ordered.subList(index, end));
            if (tied.size() > 1) {
                Map<Long, Long> draws = new HashMap<>();
                for (FixedGroupPlayerStat player : tied) {
                    draws.put(player.playerId(), random.nextLong());
                }
                tied.sort(Comparator.comparingLong(
                        (FixedGroupPlayerStat player) -> draws.get(player.playerId())));
            }
            for (FixedGroupPlayerStat player : tied) {
                ranked.add(new FixedGroupRankedPlayer(ranked.size() + 1, player));
            }
            index = end;
        }
        return List.copyOf(ranked);
    }

    private static BigDecimal winRateOrZero(FixedGroupPlayerStat player) {
        return player.winRate() == null ? BigDecimal.ZERO : player.winRate();
    }
}
