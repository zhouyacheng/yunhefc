package com.yunhefc.stats.application;

import com.yunhefc.common.time.ShanghaiTime;

import java.time.LocalDate;
import java.util.regex.Pattern;

/**
 * 赛季取值与格式校验，避免统计读路径重复实现。
 */
final class StatsSeasonResolver {

    private static final Pattern SEASON_PATTERN = Pattern.compile("\\d{4}");

    private StatsSeasonResolver() {
    }

    static boolean isSeason(String season) {
        return season != null && SEASON_PATTERN.matcher(season).matches();
    }

    /** 当前自然年赛季（Asia/Shanghai）。 */
    static String current() {
        return String.valueOf(LocalDate.now(ShanghaiTime.ZONE).getYear());
    }
}
