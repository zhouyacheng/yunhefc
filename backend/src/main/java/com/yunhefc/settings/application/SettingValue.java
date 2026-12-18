package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.time.ClockTime;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.HomeMenuSettings;
import com.yunhefc.contracts.settings.MatchDeadlineSettings;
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
        JsonNode root = parse(objectMapper, raw, context, node -> node.isObject() ? node : null);
        if (root == null) {
            return fallback;
        }
        String signup = deadlineTime(root.get("signupDeadlineTime"),
                fallback.signupDeadlineTime());
        String lock = deadlineTime(root.get("cancelLockTime"),
                fallback.cancelLockTime());
        try {
            return new MatchDeadlineSettings(signup, lock);
        } catch (BusinessException ex) {
            return fallback;
        }
    }

    private static String deadlineTime(JsonNode node, String fallback) {
        if (node == null || !node.isTextual()) {
            return fallback;
        }
        String value = node.textValue();
        return ClockTime.parse(value).isPresent() ? value : fallback;
    }

    private static Optional<Map<String, Boolean>> keyedBooleans(ObjectMapper objectMapper, String raw,
                                                                List<String> keys,
                                                                Predicate<String> fallbackVisible,
                                                                String context) {
        JsonNode root = parse(objectMapper, raw, context, node -> node.isObject() ? node : null);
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
