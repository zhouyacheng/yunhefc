package com.yunhefc.settings.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.yunhefc.contracts.settings.AutoCreateMatchTemplate;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.HomeMenuSettings;
import jakarta.validation.constraints.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;

public final class SettingsDtos {

    private SettingsDtos() {
    }

    /**
     * `autoCreateTemplate` 通过 `@JsonUnwrapped` 平铺为 9 个 `autoCreateMatch*` 响应字段，
     * 字段名定义在 `AutoCreateMatchTemplate`；`autoCreateMatchTypeLabel` 为只读派生字段。
     */
    public record SettingsView(
            int maxPlayers,
            int maxGuests,
            int maxWaitlist,
            boolean autoCreateMatch,
            boolean autoGrouping,
            @JsonUnwrapped AutoCreateMatchTemplate autoCreateTemplate,
            String autoCreateMatchTypeLabel,
            String signupDeadlineTime,
            String cancelLockTime,
            DashboardChartSettings dashboardCharts,
            HomeMenuSettings homeMenus,
            String miniprogramMinVersion) {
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
            Boolean autoGrouping,
            AutoCreateMatchTemplatePatch autoCreateMatchTemplate,
            String signupDeadlineTime,
            String cancelLockTime,
            KeyedBooleanPatch dashboardCharts,
            KeyedBooleanPatch homeMenus,
            String miniprogramMinVersion) {
    }

    /** 自动建赛模板子集补丁；各字段 null 表示未传、保留原值。 */
    public record AutoCreateMatchTemplatePatch(
            String title,
            String venue,
            String homeTeam,
            String awayTeam,
            String format,
            Integer type,
            Boolean includeGuests,
            Integer scoreHome,
            Integer scoreAway) {
    }

    /**
     * 键值布尔显隐的子集更新；未传的键保留原值。
     */
    public record KeyedBooleanPatch(Map<String, Boolean> values) {

        public KeyedBooleanPatch {
            values = values == null ? Map.of() : Map.copyOf(values);
        }

        public Map<String, Boolean> merge(Map<String, Boolean> before) {
            Map<String, Boolean> merged = new LinkedHashMap<>(before);
            merged.putAll(values);
            return merged;
        }
    }

    public record SettingsUpdateRequest(@NotNull SettingsPatch settings) {
    }

    public record SettingsResponse(SettingsView settings) {
    }

    public record HomeMenusResponse(HomeMenuSettings homeMenus) {
    }

    public record AppVersionResponse(String minVersion) {
    }

    /** system_setting 键 miniprogram.version 的 JSON 结构。 */
    public record MiniprogramVersionSetting(String minVersion) {
    }
}
