package com.yunhefc.settings.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.DashboardChartSettingsPort;
import com.yunhefc.settings.domain.SystemSetting;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DashboardChartSettingsAdapter implements DashboardChartSettingsPort {

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;

    @Override
    public DashboardChartSettings load(Long teamId) {
        SystemSetting setting = systemSettingMapper.selectOne(new LambdaQueryWrapper<SystemSetting>()
                .eq(SystemSetting::getTeamId, teamId)
                .eq(SystemSetting::getSettingKey, SettingsKeys.DASHBOARD_CHARTS));
        if (setting == null) {
            return SettingDefaults.DASHBOARD_CHARTS;
        }
        return SettingValue.dashboardCharts(objectMapper, setting.getSettingValue(),
                SettingDefaults.DASHBOARD_CHARTS, "teamId=" + teamId);
    }
}
