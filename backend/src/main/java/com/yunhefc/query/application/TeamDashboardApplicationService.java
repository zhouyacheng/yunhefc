package com.yunhefc.query.application;

import com.yunhefc.common.time.ShanghaiTime;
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
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.DashboardChartSettingsPort;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardWindowView;
import com.yunhefc.query.dto.TeamDashboardDtos.MatchRegistrationView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyGoalsAssistsView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyLedgerView;
import com.yunhefc.query.dto.TeamDashboardDtos.PositionCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.RegionCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.TeamDashboardView;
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
import java.util.List;
import java.util.Map;

/**
 * M21 球队看板：跨域只读聚合在册名单、比赛与事件、报名计数与账本月度汇总（05 §3.22 DBD-01）。
 */
@Service
@RequiredArgsConstructor
public class TeamDashboardApplicationService {

    private static final int WINDOW_MONTHS = 12;
    private static final int RECENT_MATCH_LIMIT = 12;
    private static final String UNKNOWN_REGION = "未填写";

    private final TeamReadPort teamReadPort;
    private final PlayerReadPort playerReadPort;
    private final RegistrationReadPort registrationReadPort;
    private final MatchReadPort matchReadPort;
    private final EventStatsReadPort eventStatsReadPort;
    private final LedgerReadPort ledgerReadPort;
    private final DashboardChartSettingsPort dashboardChartSettingsPort;

    @Transactional(readOnly = true)
    public TeamDashboardView dashboard() {
        return build(teamReadPort.currentTeamId(), YearMonth.now(ShanghaiTime.ZONE));
    }

    /** 按指定当前月构造看板，便于单测固定窗口。 */
    TeamDashboardView build(Long teamId, YearMonth currentMonth) {
        YearMonth fromMonth = currentMonth.minusMonths(WINDOW_MONTHS - 1L);
        List<YearMonth> months = months(fromMonth, WINDOW_MONTHS);

        List<PlayerPublicSnapshot> roster = playerReadPort.findPublicRoster(teamId);
        List<MatchSnapshot> matches = matchReadPort.findRollupMatches(teamId);
        DashboardChartSettings charts = dashboardChartSettingsPort.load(teamId);

        return new TeamDashboardView(
                new DashboardWindowView(fromMonth.toString(), currentMonth.toString()),
                charts,
                positionCounts(roster),
                regionCounts(roster),
                monthlyGoalsAssists(months, matches),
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

    private List<MonthlyGoalsAssistsView> monthlyGoalsAssists(
            List<YearMonth> months, List<MatchSnapshot> matches) {
        LocalDateTime from = months.getFirst().atDay(1).atStartOfDay();
        LocalDateTime toExclusive = months.getLast().plusMonths(1).atDay(1).atStartOfDay();
        Map<Long, YearMonth> matchMonths = new HashMap<>();
        for (MatchSnapshot match : matches) {
            if (match.startAt() != null
                    && !match.startAt().isBefore(from) && match.startAt().isBefore(toExclusive)) {
                matchMonths.put(match.id(), YearMonth.from(match.startAt()));
            }
        }
        Map<YearMonth, Tally> tallies = new HashMap<>();
        if (!matchMonths.isEmpty()) {
            for (EventStatsSnapshot event : eventStatsReadPort.findByMatchIds(matchMonths.keySet())) {
                YearMonth month = matchMonths.get(event.matchId());
                if (month == null) {
                    continue;
                }
                Tally tally = tallies.computeIfAbsent(month, ignored -> new Tally());
                if (event.personalGoal()) {
                    tally.goals++;
                }
                if (event.hasAssist()) {
                    tally.assists++;
                }
            }
        }
        List<MonthlyGoalsAssistsView> views = new ArrayList<>();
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

    /** 单月进球/助攻累计，避免以 int[] 下标表达字段。 */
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
