package com.yunhefc.common.time;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

/**
 * 业务时间统一为 Asia/Shanghai 墙钟；取当前时间必须带该时区，避免依赖 JVM 默认时区。
 */
public final class ShanghaiTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    public static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);

    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private ShanghaiTime() {
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }

    /** Quartz 等第三方 API 使用 Date；仅在边界转换，不作为业务时间类型。 */
    public static LocalDateTime fromDate(Date date) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone(ZONE));
        calendar.setTime(date);
        return LocalDateTime.of(
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.DAY_OF_MONTH),
                calendar.get(Calendar.HOUR_OF_DAY),
                calendar.get(Calendar.MINUTE),
                calendar.get(Calendar.SECOND),
                calendar.get(Calendar.MILLISECOND) * 1_000_000);
    }

    /** LocalDateTime → Date，仅供 Quartz 等第三方 API 使用。 */
    public static Date toDate(LocalDateTime value) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone(ZONE));
        calendar.clear();
        calendar.set(value.getYear(), value.getMonthValue() - 1, value.getDayOfMonth(),
                value.getHour(), value.getMinute(), value.getSecond());
        calendar.set(Calendar.MILLISECOND, value.getNano() / 1_000_000);
        return calendar.getTime();
    }

    public static String formatIso(LocalDateTime value) {
        return value.atOffset(OFFSET).format(ISO_OFFSET);
    }

    /** 接受带 Z/偏移的 ISO-8601，也接受本地时间；统一转换为 Asia/Shanghai 墙钟。 */
    public static LocalDateTime parseLenient(String text) {
        String value = text.trim();
        try {
            return OffsetDateTime.parse(value).atZoneSameInstant(ZONE).toLocalDateTime();
        } catch (DateTimeParseException ignored) {
            return LocalDateTime.parse(value);
        }
    }
}
