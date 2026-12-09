package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
