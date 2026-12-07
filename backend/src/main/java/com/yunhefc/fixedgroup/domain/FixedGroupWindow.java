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
        int statsQuarter = quarterNo(statsDate);
        LocalDate expectedStart = firstDayOfQuarter(statsDate.getYear(), statsQuarter);
        if (!windowStart.equals(expectedStart)) {
            throw invalid("统计窗口起必须为统计日所在自然季度的季初: " + windowStart);
        }
        String expectedQuarter = nextQuarter(statsDate.getYear(), statsQuarter);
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
        LocalDate targetQuarterStart = firstDayOfQuarter(year, quarterNo);
        LocalDate statsDate = targetQuarterStart.minusMonths(1).withDayOfMonth(15);
        return new FixedGroupWindow(quarter, targetQuarterStart.minusMonths(3), statsDate);
    }

    /**
     * 由统计日推导目标季度与窗口；统计日必须为 3/6/9/12 月 15 日。
     */
    public static FixedGroupWindow ofStatsDate(LocalDate statsDate) {
        if (statsDate == null) {
            throw invalid("统计日不能为空");
        }
        int statsQuarter = quarterNo(statsDate);
        LocalDate windowStart = firstDayOfQuarter(statsDate.getYear(), statsQuarter);
        return new FixedGroupWindow(nextQuarter(statsDate.getYear(), statsQuarter),
                windowStart, statsDate);
    }

    /**
     * 由任意日期推导下一自然季度；用于手动生成与定时任务缺省目标季度。
     */
    public static FixedGroupWindow ofNextQuarter(LocalDate date) {
        if (date == null) {
            throw invalid("日期不能为空");
        }
        return ofQuarter(nextQuarter(date.getYear(), quarterNo(date)));
    }

    /**
     * 日期所在自然季度，例如 2026-12-15 → 2026Q4。
     */
    public static String quarterOf(LocalDate date) {
        if (date == null) {
            throw invalid("日期不能为空");
        }
        return date.getYear() + "Q" + quarterNo(date);
    }

    /** 目标季度首日。 */
    public LocalDate quarterStart() {
        return windowStart.plusMonths(3);
    }

    /** 目标季度末日（含）。 */
    public LocalDate quarterEnd() {
        return quarterStart().plusMonths(3).minusDays(1);
    }

    private static int quarterNo(LocalDate date) {
        return (date.getMonthValue() - 1) / 3 + 1;
    }

    private static LocalDate firstDayOfQuarter(int year, int quarterNo) {
        return LocalDate.of(year, (quarterNo - 1) * 3 + 1, 1);
    }

    private static String nextQuarter(int year, int quarterNo) {
        return quarterNo == 4 ? (year + 1) + "Q1" : year + "Q" + (quarterNo + 1);
    }

    public boolean contains(LocalDate date) {
        return date != null && !date.isBefore(windowStart) && !date.isAfter(statsDate);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, message);
    }
}
