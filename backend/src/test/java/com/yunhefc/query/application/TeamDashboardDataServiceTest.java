package com.yunhefc.query.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import com.yunhefc.contracts.stats.SeasonGoalsAssists;
import com.yunhefc.contracts.stats.StatsSeasonReadPort;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardDataView;
import com.yunhefc.query.dto.TeamDashboardDtos.MatchRegistrationView;
import com.yunhefc.query.dto.TeamDashboardDtos.MemberCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyGoalsAssistsView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyLedgerView;
import com.yunhefc.query.dto.TeamDashboardDtos.RegionCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.SeasonGoalsAssistsView;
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
class TeamDashboardDataServiceTest {

    private static final long TEAM_ID = 1L;
    private static final YearMonth CURRENT = YearMonth.of(2026, 12);

    @Mock
    private PlayerReadPort playerReadPort;
    @Mock
    private RegistrationReadPort registrationReadPort;
    @Mock
    private MatchReadPort matchReadPort;
    @Mock
    private StatsSeasonReadPort statsSeasonReadPort;
    @Mock
    private EventStatsReadPort eventStatsReadPort;
    @Mock
    private LedgerReadPort ledgerReadPort;

    @InjectMocks
    private TeamDashboardDataService service;

    @BeforeEach
    void stubDefaults() {
        lenient().when(statsSeasonReadPort.seasonGoalsAssists(eq(TEAM_ID), any()))
                .thenReturn(List.of(new SeasonGoalsAssists("2026", 0, 0)));
        lenient().when(eventStatsReadPort.findByMatchIds(any())).thenReturn(List.of());
    }

    @Test
    void buildsTwelveMonthWindowWithZeroFilledSeries() {
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of());
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of());
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        DashboardDataView view = service.load(TEAM_ID, CURRENT);

        assertThat(view.window().fromMonth()).isEqualTo("2026-01");
        assertThat(view.window().toMonth()).isEqualTo("2026-12");
        assertThat(view.seasonGoalsAssists()).hasSize(1);
        assertThat(view.seasonGoalsAssists().getFirst().season()).isEqualTo("2026");
        assertThat(view.seasonGoalsAssists().getFirst().goals()).isZero();
        assertThat(view.ledgerMonthly()).hasSize(12);
        assertThat(view.ledgerMonthly())
                .allSatisfy(row -> {
                    assertThat(row.income()).isEqualByComparingTo("0.00");
                    assertThat(row.expense()).isEqualByComparingTo("0.00");
                });
    }

    @Test
    void memberCountsUseActiveFormalRosterAndActiveGuests() {
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of(
                player(0, "上海"),
                player(1, "上海")));
        when(playerReadPort.countActiveGuests(TEAM_ID)).thenReturn(3);
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of());
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        DashboardDataView view = service.load(TEAM_ID, CURRENT);

        assertThat(view.members())
                .extracting(MemberCountView::formalCount, MemberCountView::guestCount)
                .containsExactly(2, 3);
    }

    @Test
    void mapsSeasonGoalsAssistsFromStatsSummary() {
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of(player(1, "上海")));
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of());
        when(statsSeasonReadPort.seasonGoalsAssists(eq(TEAM_ID), eq(List.of(1L))))
                .thenReturn(List.of(
                        new SeasonGoalsAssists("2025", 12, 7),
                        new SeasonGoalsAssists("2026", 3, 4)));
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        DashboardDataView view = service.load(TEAM_ID, CURRENT);

        assertThat(view.seasonGoalsAssists())
                .extracting(SeasonGoalsAssistsView::season, SeasonGoalsAssistsView::goals,
                        SeasonGoalsAssistsView::assists)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("2025", 12, 7),
                        org.assertj.core.groups.Tuple.tuple("2026", 3, 4));
    }

    @Test
    void monthlyGoalsAssistsUseMatchMonthAndCurrentRosterOnly() {
        when(playerReadPort.findPublicRoster(TEAM_ID)).thenReturn(List.of(player(1, null)));
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of(
                match(11L, "2026-12-01T16:00:00", 4),
                match(12L, "2026-11-01T16:00:00", 4),
                match(13L, "2026-10-01T16:00:00", 0),
                match(14L, "2025-12-01T16:00:00", 4)));
        when(registrationReadPort.queueCounts(any())).thenReturn(Map.of());
        when(eventStatsReadPort.findByMatchIds(any())).thenReturn(List.of(
                new EventStatsSnapshot(11L, 0, 1L, 2L),
                new EventStatsSnapshot(11L, 0, 2L, 1L),
                new EventStatsSnapshot(11L, 1, 1L, null),
                new EventStatsSnapshot(12L, 0, 1L, null),
                new EventStatsSnapshot(13L, 0, 1L, null),
                new EventStatsSnapshot(14L, 0, 1L, null)));
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        DashboardDataView view = service.load(TEAM_ID, CURRENT);

        assertThat(view.monthlyGoalsAssists()).hasSize(12);
        assertThat(view.monthlyGoalsAssists().getFirst().month()).isEqualTo("2026-01");
        assertThat(view.monthlyGoalsAssists())
                .extracting(MonthlyGoalsAssistsView::month, MonthlyGoalsAssistsView::goals,
                        MonthlyGoalsAssistsView::assists)
                .contains(
                        org.assertj.core.groups.Tuple.tuple("2026-10", 1, 0),
                        org.assertj.core.groups.Tuple.tuple("2026-11", 1, 0),
                        org.assertj.core.groups.Tuple.tuple("2026-12", 1, 1));
        // 窗口外比赛与不在册球员（含乌龙、外挂进球/助攻）不计。
        assertThat(view.monthlyGoalsAssists().stream().mapToInt(MonthlyGoalsAssistsView::goals).sum())
                .isEqualTo(3);
        assertThat(view.monthlyGoalsAssists().stream().mapToInt(MonthlyGoalsAssistsView::assists).sum())
                .isEqualTo(1);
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

        DashboardDataView view = service.load(TEAM_ID, CURRENT);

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
        when(registrationReadPort.queueCounts(org.mockito.ArgumentMatchers.any()))
                .thenReturn(Map.of(13L, new RegistrationQueueCounts(8, 2, 1)));
        when(ledgerReadPort.findMonthlyTotals(TEAM_ID, YearMonth.of(2026, 1), CURRENT))
                .thenReturn(List.of());

        DashboardDataView view = service.load(TEAM_ID, CURRENT);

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

        DashboardDataView view = service.load(TEAM_ID, CURRENT);

        MonthlyLedgerView march = view.ledgerMonthly().get(2);
        assertThat(march.month()).isEqualTo("2026-03");
        assertThat(march.income()).isEqualByComparingTo("1200.00");
        assertThat(march.expense()).isEqualByComparingTo("800.50");
        assertThat(view.ledgerMonthly().get(0).income()).isEqualByComparingTo("0.00");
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
