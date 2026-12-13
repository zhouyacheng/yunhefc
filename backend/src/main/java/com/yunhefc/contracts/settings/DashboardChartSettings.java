package com.yunhefc.contracts.settings;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 球队看板图表显隐配置；键固定为 {@link #KEYS}，缺失时按全部展示（P-211）。
 */
public record DashboardChartSettings(@JsonValue Map<String, Boolean> values) {

    /** 图表键；新增图表需同步前端键表、DTO 与页面渲染。 */
    public static final List<String> KEYS = List.of(
            "positions", "goals", "monthlyGoals", "registrations", "regions", "ledger");

    public static final DashboardChartSettings ALL_VISIBLE = allVisible();

    public DashboardChartSettings {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    public boolean visible(String key) {
        return values.getOrDefault(key, true);
    }

    private static DashboardChartSettings allVisible() {
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (String key : KEYS) {
            values.put(key, true);
        }
        return new DashboardChartSettings(values);
    }
}
