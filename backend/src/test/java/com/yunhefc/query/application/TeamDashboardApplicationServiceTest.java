package com.yunhefc.query.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.yunhefc.contracts.event.EventStatsReadPort;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.ledger.LedgerMonthlyTotal;
import com.yunhefc.contracts.ledger.LedgerReadPort;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.player.PlayerPublicSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.registration.RegistrationQueueCounts;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.DashboardChartSettingsPort;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.query.dto.TeamDashboardDtos.MatchRegistrationView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyGoalsAssistsView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyLedgerView;
import com.yunhefc.query.dto.TeamDashboardDtos.RegionCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.TeamDashboardView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@ExtendWith(MockitoExtension.class)
class TeamDashboardApplicationServiceTest {

    private static final long TEAM_ID = 1L;
    private static final YearMonth CURRENT = YearMonth.of(2026, 12);

    @Mock
    private TeamReadPort teamReadPort;
    @Mock
    private PlayerReadPort playerReadPort;
    @Mock
    private RegistrationReadPort registrationReadPort;
    @Mock
    private MatchReadPort matchReadPort;
    @Mock
    private EventStatsReadPort eventStatsReadPort;
    @Mock
    private LedgerReadPort ledgerReadPort;
    @Mock
    private DashboardChartSettingsPort dashboardChartSettingsPort;

    @InjectMocks
    private TeamDashboardApplicationService service;

    @BeforeEach
    void stubDefaultChartVisibility() {
        lenient().when(dashboardChartSettingsPort.load(TEAM_ID))
                .thenReturn(DashboardChartSettings.ALL_VISIBLE);
    }

    @Test
    void buildsTwelveMonthWindowWithZeroFilledSeries() {
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of());
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of());
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        TeamDashboardView view = service.build(TEAM_ID, CURRENT);

        assertThat(view.window().fromMonth()).isEqualTo("2026-01");
        assertThat(view.window().toMonth()).isEqualTo("2026-12");
        assertThat(view.monthlyGoalsAssists()).hasSize(12);
        assertThat(view.monthlyGoalsAssists().getFirst().month()).isEqualTo("2026-01");
        assertThat(view.monthlyGoalsAssists().getLast().month()).isEqualTo("2026-12");
        assertThat(view.monthlyGoalsAssists())
                .allSatisfy(row -> assertThat(row.goals()).isZero());
        assertThat(view.ledgerMonthly()).hasSize(12);
        assertThat(view.ledgerMonthly())
                .allSatisfy(row -> {
                    assertThat(row.income()).isEqualByComparingTo("0.00");
                    assertThat(row.expense()).isEqualByComparingTo("0.00");
                });
    }

    @Test
    void aggregatesGoalsAndAssistsByMatchMonthExcludingOwnGoalsAndOtherMonths() {
        MatchSnapshot january = match(1L, "2026-01-10T16:00:00", 4);
        MatchSnapshot november = match(2L, "2026-11-10T16:00:00", 4);
        MatchSnapshot previousYear = match(3L, "2025-12-10T16:00:00", 4);
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of());
        when(matchReadPort.findRollupMatches(TEAM_ID))
                .thenReturn(List.of(january, november, previousYear));
        when(eventStatsReadPort.findByMatchIds(
                java.util.Set.of(1L, 2L)))
                .thenReturn(List.of(
                        new EventStatsSnapshot(1L, 0, 10L, 20L),
                        new EventStatsSnapshot(1L, 0, 20L, null),
                        new EventStatsSnapshot(1L, 1, 30L, null),
                        new EventStatsSnapshot(2L, 0, 10L, null)));
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        TeamDashboardView view = service.build(TEAM_ID, CURRENT);

        MonthlyGoalsAssistsView jan = view.monthlyGoalsAssists().get(0);
        assertThat(jan.month()).isEqualTo("2026-01");
        assertThat(jan.goals()).isEqualTo(2);
        assertThat(jan.assists()).isEqualTo(1);
        MonthlyGoalsAssistsView nov = view.monthlyGoalsAssists().get(10);
        assertThat(nov.month()).isEqualTo("2026-11");
        assertThat(nov.goals()).isEqualTo(1);
        assertThat(nov.assists()).isZero();
    }

    @Test
    void positionAndRegionSnapshotCountsOnlyRosterPlayers() {
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of(
                player(0, "上海"),
                player(1, "上海"),
                player(1, null),
                player(1, "  "),
                player(3, "苏州")));
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of());
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        TeamDashboardView view = service.build(TEAM_ID, CURRENT);

        assertThat(view.positions()).hasSize(4);
        assertThat(view.positions().get(0).count()).isEqualTo(1);
        assertThat(view.positions().get(1).count()).isEqualTo(3);
        assertThat(view.positions().get(2).count()).isZero();
        assertThat(view.positions().get(3).count()).isEqualTo(1);

        assertThat(view.regions())
                .extracting(RegionCountView::regionLabel, RegionCountView::count)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("上海", 2),
                        org.assertj.core.groups.Tuple.tuple("未填写", 2),
                        org.assertj.core.groups.Tuple.tuple("苏州", 1));
    }

    @Test
    void matchRegistrationsTakeLatestTwelveFinishedMatchesAscending() {
        List<MatchSnapshot> matches = new ArrayList<>();
        for (int index = 1; index <= 13; index++) {
            matches.add(match((long) index,
                    java.time.LocalDate.of(2026, 1, 1).plusMonths(index - 1L) + "T16:00:00", 4));
        }
        matches.add(match(99L, "2026-12-20T16:00:00", 0));
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of());
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(matches);
        when(eventStatsReadPort.findByMatchIds(org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of());
        when(registrationReadPort.queueCounts(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Map.of(13L, new RegistrationQueueCounts(8, 2, 1)));
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        TeamDashboardView view = service.build(TEAM_ID, CURRENT);

        assertThat(view.matchRegistrations()).hasSize(12);
        assertThat(view.matchRegistrations())
                .extracting(MatchRegistrationView::matchId)
                .containsExactly(2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L, 12L, 13L);
        MatchRegistrationView latest = view.matchRegistrations().getLast();
        assertThat(latest.formalCount()).isEqualTo(8);
        assertThat(latest.guestCount()).isEqualTo(2);
        assertThat(view.matchRegistrations().getFirst().formalCount()).isZero();
    }

    @Test
    void monthlyLedgerZeroFillsAndScalesAmounts() {
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of());
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of());
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of(
                        new LedgerMonthlyTotal(YearMonth.of(2026, 3),
                                new BigDecimal("1200"), new BigDecimal("800.5"))));

        TeamDashboardView view = service.build(TEAM_ID, CURRENT);

        MonthlyLedgerView march = view.ledgerMonthly().get(2);
        assertThat(march.month()).isEqualTo("2026-03");
        assertThat(march.income()).isEqualByComparingTo("1200.00");
        assertThat(march.expense()).isEqualByComparingTo("800.50");
        assertThat(view.ledgerMonthly().get(0).income()).isEqualByComparingTo("0.00");
    }

    @Test
    void exposesConfiguredChartVisibility() {
        when(dashboardChartSettingsPort.load(TEAM_ID)).thenReturn(new DashboardChartSettings(Map.of(
                "positions", false, "goals", true, "registrations", false,
                "regions", true, "ledger", false)));
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of());
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of());
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        TeamDashboardView view = service.build(TEAM_ID, CURRENT);

        assertThat(view.charts().visible("positions")).isFalse();
        assertThat(view.charts().visible("goals")).isTrue();
        assertThat(view.charts().visible("registrations")).isFalse();
        assertThat(view.charts().visible("regions")).isTrue();
        assertThat(view.charts().visible("ledger")).isFalse();
    }

    private static PlayerPublicSnapshot player(int position, String region) {
        return new PlayerPublicSnapshot(1L, "球员", 7, position, null, null,
                region, null, null, new BigDecimal("3.00"), 1);
    }

    private static MatchSnapshot match(Long id, String startAt, int status) {
        return new MatchSnapshot(id, TEAM_ID, "比赛" + id,
                LocalDateTime.parse(startAt), LocalDateTime.parse(startAt).plusHours(2),
                LocalDateTime.parse(startAt).minusDays(1), LocalDateTime.parse(startAt),
                8, 2, 2, "场地", status, "橙队", "兰队", null,
                "2026", 1, 0, true, id.intValue(), id.intValue());
    }
}
