package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.settings.AutoGroupingSettingsPort;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AutoGroupingSettingsAdapter implements AutoGroupingSettingsPort {

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;

    @Override
    public boolean isEnabled(Long teamId) {
        String raw = SettingRows.loadValue(systemSettingMapper, teamId, SettingsKeys.AUTO_GROUPING);
        return SettingValue.bool(objectMapper, raw, SettingDefaults.AUTO_GROUPING,
                "teamId=" + teamId);
    }
}
