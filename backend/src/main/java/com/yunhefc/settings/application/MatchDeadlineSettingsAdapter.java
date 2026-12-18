package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.settings.MatchDeadlineSettings;
import com.yunhefc.contracts.settings.MatchDeadlineSettingsPort;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class MatchDeadlineSettingsAdapter implements MatchDeadlineSettingsPort {

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;

    @Override
    public MatchDeadlineSettings load(Long teamId) {
        Map<String, String> values = SettingRows.load(systemSettingMapper, teamId,
                List.of(SettingsKeys.MATCH_DEADLINE_TIMES));
        return SettingValue.matchDeadlineTimes(objectMapper, values.get(SettingsKeys.MATCH_DEADLINE_TIMES),
                MatchDeadlineSettings.DEFAULT, "teamId=" + teamId);
    }
}
