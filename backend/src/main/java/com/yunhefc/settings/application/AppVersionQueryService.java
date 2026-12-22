package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * C 端公开读取小程序最低可用版本（SET-04，免登录；05 §3.12）。
 */
@Service
@RequiredArgsConstructor
public class AppVersionQueryService {

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;
    private final TeamReadPort teamReadPort;

    @Transactional(readOnly = true)
    public String minVersion() {
        Long teamId = teamReadPort.currentTeamId();
        String raw = SettingRows.loadValue(systemSettingMapper, teamId,
                SettingsKeys.MINIPROGRAM_VERSION);
        return SettingValue.miniprogramMinVersion(objectMapper, raw,
                SettingDefaults.MINIPROGRAM_MIN_VERSION,
                "key=" + SettingsKeys.MINIPROGRAM_VERSION);
    }
}
