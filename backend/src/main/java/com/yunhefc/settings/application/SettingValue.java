package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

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
        JsonNode root = parse(objectMapper, raw, context, node -> node.isObject() ? node : null);
        if (root == null) {
            return fallback;
        }
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (String key : DashboardChartSettings.KEYS) {
            JsonNode value = root.get(key);
            values.put(key, value != null && value.isBoolean()
                    ? value.booleanValue() : fallback.visible(key));
        }
        return new DashboardChartSettings(values);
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
