package com.yunhefc.settings.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.settings.HomeMenuSettings;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.settings.infrastructure.SystemSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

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
        Map<String, String> values = SettingRows.load(systemSettingMapper, teamId,
                List.of(SettingsKeys.HOME_MENUS));
        return SettingValue.homeMenus(objectMapper, values.get(SettingsKeys.HOME_MENUS),
                SettingDefaults.HOME_MENUS, "key=" + SettingsKeys.HOME_MENUS);
    }
}
