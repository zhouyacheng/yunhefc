package com.yunhefc.query.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.DashboardChartSettingsPort;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardDataView;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardWindowView;
import com.yunhefc.query.dto.TeamDashboardDtos.MemberCountView;
import com.yunhefc.query.dto.TeamDashboardDtos.MonthlyGoalsAssistsView;
import com.yunhefc.query.dto.TeamDashboardDtos.SeasonGoalsAssistsView;
import com.yunhefc.query.dto.TeamDashboardDtos.TeamDashboardView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@ExtendWith(MockitoExtension.class)
class TeamDashboardApplicationServiceTest {

    private static final long TEAM_ID = 1L;

    @Mock
    private TeamReadPort teamReadPort;
    @Mock
    private TeamDashboardDataService dashboardDataService;
    @Mock
    private DashboardChartSettingsPort dashboardChartSettingsPort;
    @Mock
    private DashboardCachePort dashboardCache;

    @InjectMocks
    private TeamDashboardApplicationService service;

    @Test
    void cacheHitSkipsAggregationButReadsChartVisibility() {
        DashboardDataView cached = data();
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(dashboardCache.read(TEAM_ID)).thenReturn(Optional.of(cached));
        when(dashboardChartSettingsPort.load(TEAM_ID))
                .thenReturn(new DashboardChartSettings(Map.of("goals", false)));

        TeamDashboardView view = service.dashboard();

        assertThat(view.seasonGoalsAssists()).extracting(SeasonGoalsAssistsView::goals)
                .containsExactly(5);
        assertThat(view.monthlyGoalsAssists()).extracting(MonthlyGoalsAssistsView::goals)
                .containsExactly(1);
        assertThat(view.members()).extracting(MemberCountView::formalCount,
                MemberCountView::guestCount).containsExactly(2, 1);
        assertThat(view.charts().visible("goals")).isFalse();
        assertThat(view.charts().visible("members")).isTrue();
        verify(dashboardDataService, never()).load(any(), any());
        verify(dashboardCache, never()).write(any(), any());
    }

    @Test
    void cacheMissLoadsAggregationAndWritesCache() {
        DashboardDataView loaded = data();
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(dashboardCache.read(TEAM_ID)).thenReturn(Optional.empty());
        when(dashboardDataService.load(eq(TEAM_ID), any(YearMonth.class))).thenReturn(loaded);
        when(dashboardChartSettingsPort.load(TEAM_ID))
                .thenReturn(DashboardChartSettings.ALL_VISIBLE);

        TeamDashboardView view = service.dashboard();

        assertThat(view.seasonGoalsAssists()).extracting(SeasonGoalsAssistsView::goals)
                .containsExactly(5);
        assertThat(view.charts().visible("goals")).isTrue();
        assertThat(view.charts().visible("members")).isTrue();
        verify(dashboardCache).write(TEAM_ID, loaded);
    }

    private static DashboardDataView data() {
        return new DashboardDataView(
                new DashboardWindowView("2026-01", "2026-12"),
                new MemberCountView(2, 1),
                List.of(),
                List.of(),
                List.of(new SeasonGoalsAssistsView("2026", 5, 3)),
                List.of(new MonthlyGoalsAssistsView("2026-12", 1, 1)),
                List.of(),
                List.of());
    }
}
