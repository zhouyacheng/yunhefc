package com.yunhefc.stats.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * 历史排行榜导入数据校验（04 §8.1 stats_import 行、05 STA-04~07）：全部规则由应用层强校验，不使用 CHECK。
 */
public final class StatsImportRules {

    public static final String HISTORY_SEASON = "HIST";
    public static final int SOURCE_MAX = 64;
    public static final int LEGACY_ID_MAX = 255;
    public static final int KEYWORD_MAX = 100;
    public static final int COUNT_MAX = 1_000_000;

    private static final Pattern SEASON = Pattern.compile("(\\d{4}|" + HISTORY_SEASON + ")");
    private static final Pattern SOURCE = Pattern.compile("[A-Za-z0-9_.-]{1," + SOURCE_MAX + "}");

    private StatsImportRules() {
    }

    public static String requireSeason(String value) {
        String normalized = value == null ? "" : value;
        if (normalized.isEmpty()) {
            throw validationError("season", "赛季不能为空");
        }
        if (!SEASON.matcher(normalized).matches()) {
            throw validationError("season", "赛季必须为四位年份或 HIST");
        }
        return normalized;
    }

    public static String requireSource(String value) {
        String normalized = value == null ? "" : value;
        if (normalized.isEmpty()) {
            throw validationError("source", "来源不能为空");
        }
        if (!SOURCE.matcher(normalized).matches()) {
            throw validationError("source", "来源仅支持字母、数字、下划线、点和短横线，最长 64 字");
        }
        return normalized;
    }

    public static String requireLegacyPlayerId(String value) {
        String normalized = value == null ? "" : value;
        if (normalized.isBlank()) {
            throw validationError("legacyPlayerId", "旧系统球员 ID 不能为空");
        }
        if (!normalized.equals(normalized.strip())) {
            throw validationError("legacyPlayerId", "旧系统球员 ID 不能包含首尾空白");
        }
        if (normalized.length() > LEGACY_ID_MAX) {
            throw validationError("legacyPlayerId", "旧系统球员 ID 不能超过 " + LEGACY_ID_MAX + " 字");
        }
        return normalized;
    }

    public static int requireCount(String field, Integer value, String label) {
        if (value == null) {
            throw validationError(field, label + "不能为空");
        }
        if (value < 0) {
            throw validationError(field, label + "不能为负数");
        }
        if (value > COUNT_MAX) {
            throw validationError(field, label + "不能超过 " + COUNT_MAX);
        }
        return value;
    }

    public static String filterSeason(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        return requireSeason(value);
    }

    public static String filterSource(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.strip();
        if (normalized.length() > SOURCE_MAX) {
            throw validationError("source", "来源不能超过 " + SOURCE_MAX + " 字");
        }
        return normalized;
    }

    public static String normalizeKeyword(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.length() > KEYWORD_MAX) {
            throw validationError("keyword", "搜索关键字不能超过 " + KEYWORD_MAX + " 字");
        }
        return normalized;
    }

    public static BusinessException validationError(String field, String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.message(),
                Map.of("details", Map.of(field, message)));
    }
}
