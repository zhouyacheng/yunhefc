package com.yunhefc.query.application;

import com.yunhefc.contracts.event.EventStatsReadPort;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.ledger.LedgerMonthlyTotal;
import com.yunhefc.contracts.ledger.LedgerReadPort;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.player.PlayerPublicSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.registration.RegistrationQueueCounts;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.contracts.stats.StatsSeasonReadPort;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardDataView;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardWindowView;
import com.yunhefc.query.dto.TeamDashboardDtos.MatchRegistrationView;
import com.yunhefc.query.dto.TeamDashboardDtos.MemberCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyGoalsAssistsView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyLedgerView;
import com.yunhefc.query.dto.TeamDashboardDtos.PositionCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.RegionCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.SeasonGoalsAssistsView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * M21 球队看板数据聚合：在单一只读事务内组合在册名单、比赛与统计汇总、报名计数与账本月度汇总。
 */
@Service
@RequiredArgsConstructor
public class TeamDashboardDataService {

    private static final int WINDOW_MONTHS = 12;
    private static final int RECENT_MATCH_LIMIT = 12;
    private static final String UNKNOWN_REGION = "未填写";

    private final PlayerReadPort playerReadPort;
    private final RegistrationReadPort registrationReadPort;
    private final MatchReadPort matchReadPort;
    private final StatsSeasonReadPort statsSeasonReadPort;
    private final EventStatsReadPort eventStatsReadPort;
    private final LedgerReadPort ledgerReadPort;

    /** 按指定当前月构造看板数据，便于单测固定窗口。 */
    @Transactional(readOnly = true)
    public DashboardDataView load(Long teamId, YearMonth currentMonth) {
        YearMonth fromMonth = currentMonth.minusMonths(WINDOW_MONTHS - 1L);
        List<YearMonth> months = months(fromMonth, WINDOW_MONTHS);

        List<PlayerPublicSnapshot> roster = playerReadPort.findPublicRoster(teamId);
        List<MatchSnapshot> matches = matchReadPort.findRollupMatches(teamId);

        return new DashboardDataView(
                new DashboardWindowView(fromMonth.toString(), currentMonth.toString()),
                new MemberCountView(roster.size(), playerReadPort.countActiveGuests(teamId)),
                positionCounts(roster),
                regionCounts(roster),
                seasonGoalsAssists(teamId, roster),
                monthlyGoalsAssists(months, matches, roster),
                matchRegistrations(matches),
                monthlyLedger(teamId, months));
    }

    private List<PositionCountView> positionCounts(List<PlayerPublicSnapshot> roster) {
        int[] counts = new int[Position.values().length];
        for (PlayerPublicSnapshot player : roster) {
            counts[Position.of(player.position()).code()]++;
        }
        List<PositionCountView> views = new ArrayList<>();
        for (Position position : Position.values()) {
            views.add(new PositionCountView(position.code(), position.label(), counts[position.code()]));
        }
        return views;
    }

    private List<RegionCountView> regionCounts(List<PlayerPublicSnapshot> roster) {
        Map<String, Integer> counts = new HashMap<>();
        for (PlayerPublicSnapshot player : roster) {
            String region = player.region() == null || player.region().isBlank() ? null : player.region();
            counts.merge(region, 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .map(entry -> new RegionCountView(entry.getKey(),
                        entry.getKey() == null ? UNKNOWN_REGION : entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingInt(RegionCountView::count).reversed()
                        .thenComparing(RegionCountView::regionLabel))
                .toList();
    }

    private List<SeasonGoalsAssistsView> seasonGoalsAssists(
            Long teamId, List<PlayerPublicSnapshot> roster) {
        List<Long> playerIds = roster.stream().map(PlayerPublicSnapshot::id).toList();
        return statsSeasonReadPort.seasonGoalsAssists(teamId, playerIds).stream()
                .map(row -> new SeasonGoalsAssistsView(row.season(), row.goals(), row.assists()))
                .toList();
    }

    /**
     * 月度进球/助攻：按比赛开赛时间归属自然月，只计当前在册正式球员的个人进球与助攻
     * （与赛季图口径一致：GOAL 计进球、GOAL 助攻人计助攻、乌龙不计，外挂与离队球员不计）。
     */
    private List<MonthlyGoalsAssistsView> monthlyGoalsAssists(
            List<YearMonth> months, List<MatchSnapshot> matches, List<PlayerPublicSnapshot> roster) {
        LocalDateTime from = months.getFirst().atDay(1).atStartOfDay();
        LocalDateTime toExclusive = months.getLast().plusMonths(1).atDay(1).atStartOfDay();
        Map<Long, YearMonth> matchMonths = new HashMap<>();
        for (MatchSnapshot match : matches) {
            if (match.startAt() != null
                    && !match.startAt().isBefore(from) && match.startAt().isBefore(toExclusive)) {
                matchMonths.put(match.id(), YearMonth.from(match.startAt()));
            }
        }
        Set<Long> playerIds = new HashSet<>();
        for (PlayerPublicSnapshot player : roster) {
            playerIds.add(player.id());
        }
        Map<YearMonth, Tally> tallies = new HashMap<>();
        if (!matchMonths.isEmpty()) {
            for (EventStatsSnapshot event : eventStatsReadPort.findByMatchIds(matchMonths.keySet())) {
                YearMonth month = matchMonths.get(event.matchId());
                if (month == null) {
                    continue;
                }
                Tally tally = tallies.computeIfAbsent(month, ignored -> new Tally());
                if (event.personalGoal() && playerIds.contains(event.playerId())) {
                    tally.goals++;
                }
                if (event.hasAssist() && playerIds.contains(event.assistPlayerId())) {
                    tally.assists++;
                }
            }
        }
        List<MonthlyGoalsAssistsView> views = new ArrayList<>(months.size());
        for (YearMonth month : months) {
            Tally tally = tallies.getOrDefault(month, new Tally());
            views.add(new MonthlyGoalsAssistsView(month.toString(), tally.goals, tally.assists));
        }
        return views;
    }

    private List<MatchRegistrationView> matchRegistrations(List<MatchSnapshot> matches) {
        List<MatchSnapshot> recent = matches.stream()
                .filter(MatchSnapshot::finished)
                .sorted(Comparator.comparing(MatchSnapshot::startAt, Comparator.reverseOrder())
                        .thenComparing(MatchSnapshot::id, Comparator.reverseOrder()))
                .limit(RECENT_MATCH_LIMIT)
                .toList();
        Map<Long, RegistrationQueueCounts> counts =
                registrationReadPort.queueCounts(recent.stream().map(MatchSnapshot::id).toList());
        List<MatchRegistrationView> views = new ArrayList<>();
        for (int index = recent.size() - 1; index >= 0; index--) {
            MatchSnapshot match = recent.get(index);
            RegistrationQueueCounts queue = counts.getOrDefault(match.id(), RegistrationQueueCounts.EMPTY);
            views.add(new MatchRegistrationView(match.id(), match.title(), match.startAt(),
                    match.effectiveSeason(), match.seasonMatchNo(),
                    queue.confirmedCount(), queue.guestCount()));
        }
        return views;
    }

    private List<MonthlyLedgerView> monthlyLedger(Long teamId, List<YearMonth> months) {
        Map<YearMonth, LedgerMonthlyTotal> totals = new HashMap<>();
        for (LedgerMonthlyTotal total : ledgerReadPort.findMonthlyTotals(
                teamId, months.getFirst(), months.getLast())) {
            totals.put(total.month(), total);
        }
        List<MonthlyLedgerView> views = new ArrayList<>();
        for (YearMonth month : months) {
            LedgerMonthlyTotal total = totals.get(month);
            views.add(new MonthlyLedgerView(month.toString(),
                    money(total == null ? null : total.income()),
                    money(total == null ? null : total.expense())));
        }
        return views;
    }

    private static final class Tally {
        private int goals;
        private int assists;
    }

    private static List<YearMonth> months(YearMonth from, int count) {
        List<YearMonth> months = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            months.add(from.plusMonths(index));
        }
        return months;
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }
}
