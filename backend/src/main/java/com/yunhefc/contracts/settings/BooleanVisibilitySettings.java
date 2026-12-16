package com.yunhefc.contracts.settings;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 键值布尔显隐配置的公共语义：缺失键按显示处理（P-211/P-232）。
 */
public interface BooleanVisibilitySettings {

    Map<String, Boolean> values();

    default boolean visible(String key) {
        return values().getOrDefault(key, true);
    }

    static Map<String, Boolean> allVisible(List<String> keys) {
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (String key : keys) {
            values.put(key, true);
        }
        return immutableCopy(values);
    }

    static Map<String, Boolean> immutableCopy(Map<String, Boolean> values) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }
}
