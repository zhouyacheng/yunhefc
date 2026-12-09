package com.yunhefc.settings.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import jakarta.validation.constraints.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;

public final class SettingsDtos {

    private SettingsDtos() {
    }

    public record SettingsView(
            int maxPlayers,
            int maxGuests,
            int maxWaitlist,
            boolean autoCreateMatch,
            DashboardChartSettings dashboardCharts) {
    }

    /**
     * 部分更新的任意子集；null 表示未传、保留原值。
     */
    @JsonDeserialize(using = SettingsPatchDeserializer.class)
    public record SettingsPatch(
            Integer maxPlayers,
            Integer maxGuests,
            Integer maxWaitlist,
            Boolean autoCreateMatch,
            DashboardChartsPatch dashboardCharts) {
    }

    /**
     * 图表显隐的子集更新；未传的键保留原值。
     */
    public record DashboardChartsPatch(Map<String, Boolean> values) {

        public DashboardChartsPatch {
            values = values == null ? Map.of() : Map.copyOf(values);
        }

        public DashboardChartSettings merge(DashboardChartSettings before) {
            Map<String, Boolean> merged = new LinkedHashMap<>(before.values());
            merged.putAll(values);
            return new DashboardChartSettings(merged);
        }
    }

    public record SettingsUpdateRequest(@NotNull SettingsPatch settings) {
    }

    public record SettingsResponse(SettingsView settings) {
    }
}
