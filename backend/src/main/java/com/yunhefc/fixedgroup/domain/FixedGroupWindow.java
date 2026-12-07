package com.yunhefc.fixedgroup.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 季度统计窗口（GROUP-14）：目标季度、窗口起与统计日。
 *
 * <p>统计日为目标季度前一个月 15 日（仅 3/6/9/12 月 15 日）；窗口为统计日所在自然季度的
 * 季初至统计日，含首尾。例如 2026-12-15 为 2027Q1 统计，窗口 2026-10-01～2026-12-15。
 */
public record FixedGroupWindow(String quarter, LocalDate windowStart, LocalDate statsDate) {

    private static final Pattern QUARTER = Pattern.compile("(\\d{4})Q([1-4])");

    public FixedGroupWindow {
        if (quarter == null || !QUARTER.matcher(quarter).matches()) {
            throw invalid("季度格式必须为 YYYYQ1–YYYYQ4: " + quarter);
        }
        if (windowStart == null || statsDate == null) {
            throw invalid("统计窗口起止不能为空");
        }
        if (statsDate.getDayOfMonth() != 15 || statsDate.getMonthValue() % 3 != 0) {
            throw invalid("统计日必须为 3/6/9/12 月 15 日: " + statsDate);
        }
        int statsQuarter = (statsDate.getMonthValue() - 1) / 3 + 1;
        LocalDate expectedStart = LocalDate.of(
                statsDate.getYear(), (statsQuarter - 1) * 3 + 1, 1);
        if (!windowStart.equals(expectedStart)) {
            throw invalid("统计窗口起必须为统计日所在自然季度的季初: " + windowStart);
        }
        int targetYear = statsQuarter == 4 ? statsDate.getYear() + 1 : statsDate.getYear();
        int targetQuarter = statsQuarter == 4 ? 1 : statsQuarter + 1;
        String expectedQuarter = targetYear + "Q" + targetQuarter;
        if (!expectedQuarter.equals(quarter)) {
            throw invalid("目标季度必须为统计日所在季度的下一自然季度: " + quarter);
        }
    }

    /**
     * 按目标季度推导窗口；统计日取季度前一个月 15 日，窗口起取统计日所在季度的季初。
     */
    public static FixedGroupWindow ofQuarter(String quarter) {
        Matcher matcher = quarter == null ? null : QUARTER.matcher(quarter);
        if (matcher == null || !matcher.matches()) {
            throw invalid("季度格式必须为 YYYYQ1–YYYYQ4: " + quarter);
        }
        int year = Integer.parseInt(matcher.group(1));
        int quarterNo = Integer.parseInt(matcher.group(2));
        LocalDate quarterStart = LocalDate.of(year, (quarterNo - 1) * 3 + 1, 1);
        LocalDate statsDate = quarterStart.minusMonths(1).withDayOfMonth(15);
        return new FixedGroupWindow(quarter, quarterStart.minusMonths(3), statsDate);
    }

    /**
     * 由统计日推导目标季度与窗口；统计日必须为 3/6/9/12 月 15 日。
     */
    public static FixedGroupWindow ofStatsDate(LocalDate statsDate) {
        if (statsDate == null) {
            throw invalid("统计日不能为空");
        }
        int statsQuarter = (statsDate.getMonthValue() - 1) / 3 + 1;
        LocalDate windowStart = LocalDate.of(
                statsDate.getYear(), (statsQuarter - 1) * 3 + 1, 1);
        int targetYear = statsQuarter == 4 ? statsDate.getYear() + 1 : statsDate.getYear();
        int targetQuarter = statsQuarter == 4 ? 1 : statsQuarter + 1;
        return new FixedGroupWindow(targetYear + "Q" + targetQuarter, windowStart, statsDate);
    }

    /**
     * 由任意日期推导下一自然季度；用于手动生成与定时任务缺省目标季度。
     */
    public static FixedGroupWindow ofNextQuarter(LocalDate date) {
        if (date == null) {
            throw invalid("日期不能为空");
        }
        int quarterNo = (date.getMonthValue() - 1) / 3 + 1;
        String next = quarterNo == 4
                ? (date.getYear() + 1) + "Q1"
                : date.getYear() + "Q" + (quarterNo + 1);
        return ofQuarter(next);
    }

    public boolean contains(LocalDate date) {
        return date != null && !date.isBefore(windowStart) && !date.isAfter(statsDate);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, message);
    }
}
