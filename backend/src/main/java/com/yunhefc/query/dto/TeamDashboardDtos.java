package com.yunhefc.query.dto;

import com.yunhefc.contracts.settings.DashboardChartSettings;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * M21 球队看板响应（05 §3.22 DBD-01）。
 */
public final class TeamDashboardDtos {

    private TeamDashboardDtos() {
    }

    public record TeamDashboardView(
            DashboardWindowView window,
            DashboardChartSettings charts,
            List<PositionCountView> positions,
            List<RegionCountView> regions,
            List<MonthlyGoalsAssistsView> monthlyGoalsAssists,
            List<MatchRegistrationView> matchRegistrations,
            List<MonthlyLedgerView> ledgerMonthly) {
    }

    /** 统计窗口；月份为 YYYY-MM（Asia/Shanghai，含当前月）。 */
    public record DashboardWindowView(String fromMonth, String toMonth) {
    }

    public record PositionCountView(Integer position, String positionLabel, int count) {
    }

    /** region 为空表示未填写，regionLabel 固定为「未填写」。 */
    public record RegionCountView(String region, String regionLabel, int count) {
    }

    public record MonthlyGoalsAssistsView(String month, int goals, int assists) {
    }

    public record MatchRegistrationView(
            Long matchId,
            String title,
            LocalDateTime startAt,
            String season,
            Integer seasonMatchNo,
            int formalCount,
            int guestCount) {
    }

    public record MonthlyLedgerView(String month, BigDecimal income, BigDecimal expense) {
    }
}
