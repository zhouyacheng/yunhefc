package com.yunhefc.settings.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.settings.AutoCreateMatchSettingsPort;
import com.yunhefc.contracts.settings.AutoCreateMatchTemplate;
import com.yunhefc.settings.domain.SystemSetting;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AutoCreateMatchSettingsAdapter implements AutoCreateMatchSettingsPort {

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;

    @Override
    public boolean isEnabled(Long teamId) {
        SystemSetting setting = systemSettingMapper.selectOne(new LambdaQueryWrapper<SystemSetting>()
                .eq(SystemSetting::getTeamId, teamId)
                .eq(SystemSetting::getSettingKey, SettingsKeys.AUTO_CREATE_MATCH));
        if (setting == null) {
            return SettingDefaults.AUTO_CREATE_MATCH;
        }
        return SettingValue.bool(objectMapper, setting.getSettingValue(),
                SettingDefaults.AUTO_CREATE_MATCH, "teamId=" + teamId);
    }

    @Override
    public AutoCreateMatchTemplate loadTemplate(Long teamId) {
        String raw = SettingRows.loadValue(systemSettingMapper, teamId, SettingsKeys.AUTO_CREATE_TEMPLATE);
        return SettingValue.autoCreateMatchTemplate(objectMapper, raw,
                SettingDefaults.AUTO_CREATE_MATCH_TEMPLATE, "teamId=" + teamId);
    }
}
