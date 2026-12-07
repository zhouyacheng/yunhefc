package com.yunhefc.fixedgroup.domain;

import com.yunhefc.contracts.attendance.AttendanceSnapshot;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.grouping.SavedGroupingSnapshot;
import com.yunhefc.contracts.match.MatchSnapshot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 季度统计口径（GROUP-16）：
 *
 * <ul>
 *   <li>出勤：窗口内已结束且未取消的全部球队比赛；分母只计算比赛日不早于球员建档时间
 *       （在册期间）；{@code PRESENT + TEMP_PRESENT} 计出勤，无比赛按 0。</li>
 *   <li>胜率：沿用队内赛胜率口径——已保存分组、已结束未取消、比分已知；平局计分母不计胜，
 *       限定窗口与在册期间；无出场为 null。</li>
 *   <li>进球+助攻：窗口内事件汇总，乌龙不计；助攻只统计进球事件的助攻人。</li>
 *   <li>星级取 {@code player.skill}，缺省 3.00。</li>
 * </ul>
 *
 * <p>本类是纯领域计算：输入由应用层一次性批量读取，不写任何业务表。
 */
public final class FixedGroupStatsAggregator {

    private static final BigDecimal DEFAULT_STAR = new BigDecimal("3.00");
    private static final BigDecimal ZERO_RATE = BigDecimal.ZERO.setScale(4);
    private static final int RATE_SCALE = 4;
    private static final int STAR_SCALE = 2;

    private FixedGroupStatsAggregator() {
    }

    public static List<FixedGroupPlayerStat> aggregate(
            FixedGroupWindow window,
            Collection<FixedGroupRosterPlayer> roster,
            Collection<MatchSnapshot> matches,
            Collection<AttendanceSnapshot> attendance,
            Collection<EventStatsSnapshot> events,
            Map<Long, SavedGroupingSnapshot> groupings,
            Map<Long, FixedGroupMatchScore> scores) {

        Map<Long, FixedGroupRosterPlayer> players = new TreeMap<>();
        for (FixedGroupRosterPlayer player : roster) {
            players.put(player.playerId(), player);
        }

        Map<Long, MatchSnapshot> eligibleById = new HashMap<>();
        for (MatchSnapshot match : eligibleMatches(window, matches)) {
            eligibleById.put(match.id(), match);
        }

        Map<Long, Integer> present = new HashMap<>();
        Map<Long, Set<Long>> appeared = new HashMap<>();
        for (AttendanceSnapshot record : attendance) {
            MatchSnapshot match = eligibleById.get(record.matchId());
            if (match == null || record.playerId() == null || !record.countsAsAppearance()) {
                continue;
            }
            if (!eligibleFor(players, record.playerId(), match, window)) {
                continue;
            }
            present.merge(record.playerId(), 1, Integer::sum);
            appeared.computeIfAbsent(record.matchId(), ignored -> new HashSet<>())
                    .add(record.playerId());
        }

        Map<Long, Integer> goals = new HashMap<>();
        Map<Long, Integer> assists = new HashMap<>();
        for (EventStatsSnapshot event : events) {
            MatchSnapshot match = eligibleById.get(event.matchId());
            if (match == null || !event.personalGoal()) {
                continue;
            }
            if (eligibleFor(players, event.playerId(), match, window)) {
                goals.merge(event.playerId(), 1, Integer::sum);
            }
            if (event.assistPlayerId() != null
                    && eligibleFor(players, event.assistPlayerId(), match, window)) {
                assists.merge(event.assistPlayerId(), 1, Integer::sum);
            }
        }

        Map<Long, Integer> internalAppearances = new HashMap<>();
        Map<Long, Integer> internalWins = new HashMap<>();
        for (Map.Entry<Long, Set<Long>> entry : appeared.entrySet()) {
            MatchSnapshot match = eligibleById.get(entry.getKey());
            if (match == null || !match.internal()) {
                continue;
            }
            SavedGroupingSnapshot grouping = groupings.get(match.id());
            FixedGroupMatchScore score = scores.get(match.id());
            if (grouping == null || score == null || !score.known()) {
                continue;
            }
            for (Long playerId : entry.getValue()) {
                if (!players.containsKey(playerId)) {
                    continue;
                }
                internalAppearances.merge(playerId, 1, Integer::sum);
                if (score.teamWon(grouping.playerTeams().get(playerId))) {
                    internalWins.merge(playerId, 1, Integer::sum);
                }
            }
        }

        List<FixedGroupPlayerStat> stats = new ArrayList<>(players.size());
        for (FixedGroupRosterPlayer player : players.values()) {
            Long playerId = player.playerId();
            int total = 0;
            for (MatchSnapshot match : eligibleById.values()) {
                if (eligibleFor(players, playerId, match, window)) {
                    total++;
                }
            }
            int presentCount = present.getOrDefault(playerId, 0);
            int appearances = internalAppearances.getOrDefault(playerId, 0);
            int wins = internalWins.getOrDefault(playerId, 0);
            stats.add(new FixedGroupPlayerStat(
                    playerId,
                    presentCount,
                    total,
                    ratio(presentCount, total),
                    star(player.skill()),
                    appearances == 0 ? null : ratio(wins, appearances),
                    goals.getOrDefault(playerId, 0),
                    assists.getOrDefault(playerId, 0),
                    player.position(),
                    player.secondaryPosition(),
                    player.thirdPosition()));
        }
        return List.copyOf(stats);
    }

    /**
     * 窗口内可统计的比赛：已结束、未取消且开赛日期落在窗口内（含首尾）。
     */
    public static List<MatchSnapshot> eligibleMatches(FixedGroupWindow window,
                                                      Collection<MatchSnapshot> matches) {
        return matches.stream()
                .filter(match -> !match.cancelled() && match.finished() && match.startAt() != null)
                .filter(match -> window.contains(match.startAt().toLocalDate()))
                .toList();
    }

    /**
     * 比赛日不早于球员建档日；建档时间为空（历史脏数据）时按窗口起点处理。
     */
    private static boolean eligibleFor(Map<Long, FixedGroupRosterPlayer> players, Long playerId,
                                       MatchSnapshot match, FixedGroupWindow window) {
        FixedGroupRosterPlayer player = players.get(playerId);
        if (player == null || match.startAt() == null) {
            return false;
        }
        LocalDate joined = player.joinedAt() == null
                ? window.windowStart() : player.joinedAt().toLocalDate();
        return !match.startAt().toLocalDate().isBefore(joined);
    }

    private static BigDecimal ratio(int numerator, int denominator) {
        if (denominator == 0) {
            return ZERO_RATE;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), RATE_SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal star(BigDecimal skill) {
        return (skill == null ? DEFAULT_STAR : skill).setScale(STAR_SCALE, RoundingMode.HALF_UP);
    }
}
