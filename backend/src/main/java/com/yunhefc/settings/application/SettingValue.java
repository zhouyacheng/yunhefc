package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.time.ClockTime;
import com.yunhefc.contracts.settings.AutoCreateMatchTemplate;
import com.yunhefc.contracts.settings.AutoCreateMatchType;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.HomeMenuSettings;
import com.yunhefc.contracts.settings.MatchDeadlineSettings;
import com.yunhefc.settings.dto.SettingsDtos.MiniprogramVersionSetting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * system_setting 配置值的统一解析：缺失、类型不符或无法解析时回落默认值。
 */
final class SettingValue {

    private static final Logger log = LoggerFactory.getLogger(SettingValue.class);

    private SettingValue() {
    }

    static boolean bool(ObjectMapper objectMapper, String raw, boolean fallback, String context) {
        Boolean value = parse(objectMapper, raw, context,
                node -> node.isBoolean() ? node.booleanValue() : null);
        return value == null ? fallback : value;
    }

    static int integer(ObjectMapper objectMapper, String raw, int fallback, String context) {
        Integer value = parse(objectMapper, raw, context,
                node -> node.isIntegralNumber() && node.canConvertToInt() ? node.intValue() : null);
        return value == null ? fallback : value;
    }

    /** 图表显隐对象：缺失字段按默认值，非法字段按默认值，整体非法回落全部默认。 */
    static DashboardChartSettings dashboardCharts(ObjectMapper objectMapper, String raw,
                                                  DashboardChartSettings fallback, String context) {
        return keyedBooleans(objectMapper, raw, DashboardChartSettings.KEYS, fallback::visible, context)
                .map(DashboardChartSettings::new)
                .orElse(fallback);
    }

    /** 首页菜单显隐对象：缺失字段按默认值，非法字段按默认值，整体非法回落全部默认。 */
    static HomeMenuSettings homeMenus(ObjectMapper objectMapper, String raw,
                                      HomeMenuSettings fallback, String context) {
        return keyedBooleans(objectMapper, raw, HomeMenuSettings.KEYS, fallback::visible, context)
                .map(HomeMenuSettings::new)
                .orElse(fallback);
    }

    /** 报名截止/锁定时刻：字段缺失或非法按默认，整体顺序（截止 <= 锁定）非法回落默认。 */
    static MatchDeadlineSettings matchDeadlineTimes(ObjectMapper objectMapper, String raw,
                                                    MatchDeadlineSettings fallback, String context) {
        JsonNode root = parseObject(objectMapper, raw, context);
        String signup = validText(root, "signupDeadlineTime",
                value -> ClockTime.parse(value).isPresent(), fallback.signupDeadlineTime());
        String lock = validText(root, "cancelLockTime",
                value -> ClockTime.parse(value).isPresent(), fallback.cancelLockTime());
        try {
            return new MatchDeadlineSettings(signup, lock);
        } catch (BusinessException ex) {
            return fallback;
        }
    }

    /** 自动建赛模板：缺失或非法字段按字段级回退默认，非法字段记 debug 日志。 */
    static AutoCreateMatchTemplate autoCreateMatchTemplate(ObjectMapper objectMapper, String raw,
                                                          AutoCreateMatchTemplate fallback,
                                                          String context) {
        JsonNode root = parseObject(objectMapper, raw, context);
        if (root == null) {
            return fallback;
        }
        return new AutoCreateMatchTemplate(
                templateText(root, AutoCreateMatchTemplate.TITLE_FIELD,
                        AutoCreateMatchTemplate.TITLE_MAX_LENGTH, fallback.title(), context),
                templateText(root, AutoCreateMatchTemplate.VENUE_FIELD,
                        AutoCreateMatchTemplate.VENUE_MAX_LENGTH, fallback.venue(), context),
                templateText(root, AutoCreateMatchTemplate.HOME_TEAM_FIELD,
                        AutoCreateMatchTemplate.TEAM_MAX_LENGTH, fallback.homeTeam(), context),
                templateText(root, AutoCreateMatchTemplate.AWAY_TEAM_FIELD,
                        AutoCreateMatchTemplate.TEAM_MAX_LENGTH, fallback.awayTeam(), context),
                templateText(root, AutoCreateMatchTemplate.FORMAT_FIELD,
                        AutoCreateMatchTemplate.FORMAT_MAX_LENGTH, fallback.format(), context),
                templateType(root, fallback.type(), context),
                templateBoolean(root, AutoCreateMatchTemplate.INCLUDE_GUESTS_FIELD,
                        fallback.includeGuests(), context),
                templateInt(root, AutoCreateMatchTemplate.SCORE_HOME_FIELD, 0,
                        AutoCreateMatchTemplate.MAX_SCORE, fallback.scoreHome(), context),
                templateInt(root, AutoCreateMatchTemplate.SCORE_AWAY_FIELD, 0,
                        AutoCreateMatchTemplate.MAX_SCORE, fallback.scoreAway(), context));
    }

    /** 小程序最低版本：缺失、字段非法或格式非法回落空字符串（不限制）。 */
    static String miniprogramMinVersion(ObjectMapper objectMapper, String raw,
                                        String fallback, String context) {
        JsonNode root = parseObject(objectMapper, raw, context);
        if (root == null) {
            return fallback;
        }
        try {
            MiniprogramVersionSetting setting =
                    objectMapper.treeToValue(root, MiniprogramVersionSetting.class);
            String value = setting == null ? null : setting.minVersion();
            return MiniprogramVersionRules.isValid(value) ? value : fallback;
        } catch (Exception ex) {
            log.debug("系统配置键值类型不合法，使用默认值, {}", context);
            return fallback;
        }
    }

    private static JsonNode parseObject(ObjectMapper objectMapper, String raw, String context) {
        return parse(objectMapper, raw, context, node -> node.isObject() ? node : null);
    }

    private static String validText(JsonNode root, String field, Predicate<String> valid,
                                    String fallback) {
        JsonNode node = root == null ? null : root.get(field);
        if (node == null || !node.isTextual()) {
            return fallback;
        }
        String value = node.textValue();
        return valid.test(value) ? value : fallback;
    }

    private static String templateText(JsonNode root, String field, int maxLength,
                                       String fallback, String context) {
        return templateField(root, field, context, fallback, node -> {
            if (!node.isTextual()) {
                return null;
            }
            String stripped = node.textValue().strip();
            return !stripped.isEmpty() && stripped.length() <= maxLength ? stripped : null;
        });
    }

    private static AutoCreateMatchType templateType(JsonNode root, AutoCreateMatchType fallback,
                                                    String context) {
        return templateField(root, AutoCreateMatchTemplate.TYPE_FIELD, context, fallback, node -> {
            if (!node.isIntegralNumber() || !node.canConvertToInt()) {
                return null;
            }
            try {
                return AutoCreateMatchType.of(node.intValue());
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        });
    }

    private static boolean templateBoolean(JsonNode root, String field, boolean fallback,
                                           String context) {
        return templateField(root, field, context, fallback,
                node -> node.isBoolean() ? node.booleanValue() : null);
    }

    private static int templateInt(JsonNode root, String field, int min, int max, int fallback,
                                   String context) {
        return templateField(root, field, context, fallback, node -> {
            if (!node.isIntegralNumber() || !node.canConvertToInt()) {
                return null;
            }
            int value = node.intValue();
            return value >= min && value <= max ? value : null;
        });
    }

    private static <T> T templateField(JsonNode root, String field, String context, T fallback,
                                       Function<JsonNode, T> reader) {
        JsonNode node = root.get(field);
        T value = node == null ? null : reader.apply(node);
        if (value == null) {
            log.debug("系统配置字段缺失或非法，使用默认值, context={} field={}", context, field);
            return fallback;
        }
        return value;
    }

    private static Optional<Map<String, Boolean>> keyedBooleans(ObjectMapper objectMapper, String raw,
                                                                List<String> keys,
                                                                Predicate<String> fallbackVisible,
                                                                String context) {
        JsonNode root = parseObject(objectMapper, raw, context);
        if (root == null) {
            return Optional.empty();
        }
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (String key : keys) {
            JsonNode value = root.get(key);
            values.put(key, value != null && value.isBoolean()
                    ? value.booleanValue() : fallbackVisible.test(key));
        }
        return Optional.of(values);
    }

    private static <T> T parse(ObjectMapper objectMapper, String raw, String context,
                               Function<JsonNode, T> reader) {
        if (raw == null) {
            return null;
        }
        try {
            T value = reader.apply(objectMapper.readTree(raw));
            if (value == null) {
                log.debug("系统配置键值类型不合法，使用默认值, {}", context);
            }
            return value;
        } catch (Exception ex) {
            log.debug("系统配置键无法解析，使用默认值, {}", context, ex);
            return null;
        }
    }
}
