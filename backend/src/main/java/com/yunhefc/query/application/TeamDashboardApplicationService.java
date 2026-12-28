package com.yunhefc.query.application;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.DashboardChartSettingsPort;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardDataView;
import com.yunhefc.query.dto.TeamDashboardDtos.TeamDashboardView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.YearMonth;

/**
 * M21 球队看板（05 §3.22 DBD-01）：聚合结果缓存 10 分钟，缓存 I/O 在只读事务外完成；
 * 图表显隐每次实时读取，保证 B09 配置立即生效。
 */
@Service
@RequiredArgsConstructor
public class TeamDashboardApplicationService {

    private final TeamReadPort teamReadPort;
    private final TeamDashboardDataService dashboardDataService;
    private final DashboardChartSettingsPort dashboardChartSettingsPort;
    private final DashboardCachePort dashboardCache;

    /**
     * 缓存编排入口：缓存读写与图表显隐读取刻意留在事务外；聚合查询的只读事务边界在
     * {@link TeamDashboardDataService#load(Long, YearMonth)}。
     */
    public TeamDashboardView dashboard() {
        Long teamId = teamReadPort.currentTeamId();
        DashboardDataView data = dashboardCache.read(teamId)
                .orElseGet(() -> loadAndCache(teamId));
        return toView(data, dashboardChartSettingsPort.load(teamId));
    }

    private DashboardDataView loadAndCache(Long teamId) {
        DashboardDataView data = dashboardDataService.load(teamId, YearMonth.now(ShanghaiTime.ZONE));
        dashboardCache.write(teamId, data);
        return data;
    }

    private static TeamDashboardView toView(DashboardDataView data, DashboardChartSettings charts) {
        return new TeamDashboardView(
                data.window(),
                charts,
                data.members(),
                data.positions(),
                data.regions(),
                data.seasonGoalsAssists(),
                data.monthlyGoalsAssists(),
                data.matchRegistrations(),
                data.ledgerMonthly());
    }
}
