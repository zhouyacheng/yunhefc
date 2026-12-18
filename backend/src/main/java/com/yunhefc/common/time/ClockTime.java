package com.yunhefc.common.time;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.time.LocalTime;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 24 小时制墙钟时刻（HH:mm），用于系统配置等仅需时分边界的场景。
 */
public record ClockTime(int hour, int minute) implements Comparable<ClockTime> {

    private static final Pattern HH_MM = Pattern.compile("^([01]\\d|2[0-3]):([0-5]\\d)$");

    public ClockTime {
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "时刻必须在 00:00-23:59 之间");
        }
    }

    public static Optional<ClockTime> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }
        Matcher matcher = HH_MM.matcher(value);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new ClockTime(
                Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2))));
    }

    public LocalTime toLocalTime() {
        return LocalTime.of(hour, minute);
    }

    public boolean isAfter(ClockTime other) {
        return compareTo(other) > 0;
    }

    @Override
    public int compareTo(ClockTime other) {
        int hourCompare = Integer.compare(hour, other.hour);
        return hourCompare != 0 ? hourCompare : Integer.compare(minute, other.minute);
    }
}
