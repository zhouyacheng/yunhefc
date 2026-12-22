package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.settings.HomeMenuSettings;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * C 端公开读取首页功能菜单显隐（SET-03，免登录；05 §3.12）。
 */
@Service
@RequiredArgsConstructor
public class HomeMenuQueryService {

    private final SystemSettingMapper systemSettingMapper;
    private final ObjectMapper objectMapper;
    private final TeamReadPort teamReadPort;

    @Transactional(readOnly = true)
    public HomeMenuSettings current() {
        Long teamId = teamReadPort.currentTeamId();
        String raw = SettingRows.loadValue(systemSettingMapper, teamId, SettingsKeys.HOME_MENUS);
        return SettingValue.homeMenus(objectMapper, raw, SettingDefaults.HOME_MENUS,
                "key=" + SettingsKeys.HOME_MENUS);
    }
}
