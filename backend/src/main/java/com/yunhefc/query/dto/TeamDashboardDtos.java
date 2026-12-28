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
            MemberCountView members,
            List<PositionCountView> positions,
            List<RegionCountView> regions,
            List<SeasonGoalsAssistsView> seasonGoalsAssists,
            List<MonthlyGoalsAssistsView> monthlyGoalsAssists,
            List<MatchRegistrationView> matchRegistrations,
            List<MonthlyLedgerView> ledgerMonthly) {
    }

    /** 缓存载荷：不含 charts，图表显隐每次实时读取。 */
    public record DashboardDataView(
            DashboardWindowView window,
            MemberCountView members,
            List<PositionCountView> positions,
            List<RegionCountView> regions,
            List<SeasonGoalsAssistsView> seasonGoalsAssists,
            List<MonthlyGoalsAssistsView> monthlyGoalsAssists,
            List<MatchRegistrationView> matchRegistrations,
            List<MonthlyLedgerView> ledgerMonthly) {
    }

    /** 统计窗口；月份为 YYYY-MM（Asia/Shanghai，含当前月）。 */
    public record DashboardWindowView(String fromMonth, String toMonth) {
    }

    /** 当前在册人数：正式与外挂分列（均仅计未删除且账号 ACTIVE 的球员档案）。 */
    public record MemberCountView(int formalCount, int guestCount) {
    }

    public record PositionCountView(Integer position, String positionLabel, int count) {
    }

    /** region 为空表示未填写，regionLabel 固定为「未填写」。 */
    public record RegionCountView(String region, String regionLabel, int count) {
    }

    public record SeasonGoalsAssistsView(String season, int goals, int assists) {
    }

    /** 近 12 个自然月的进球/助攻，月份为 YYYY-MM。 */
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
