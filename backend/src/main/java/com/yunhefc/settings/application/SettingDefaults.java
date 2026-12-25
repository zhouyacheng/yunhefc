package com.yunhefc.settings.application;

import com.yunhefc.contracts.settings.AutoCreateMatchTemplate;
import com.yunhefc.contracts.settings.DashboardChartSettings;
import com.yunhefc.contracts.settings.HomeMenuSettings;

/**
 * system_setting 缺失或非法时的默认值；写入侧与读取侧共用。
 */
final class SettingDefaults {

    static final int MAX_PLAYERS = 30;
    static final int MAX_GUESTS = 4;
    static final int MAX_WAITLIST = 2;
    static final boolean AUTO_CREATE_MATCH = true;
    static final AutoCreateMatchTemplate AUTO_CREATE_MATCH_TEMPLATE = AutoCreateMatchTemplate.DEFAULT;
    static final boolean AUTO_GROUPING = true;
    static final DashboardChartSettings DASHBOARD_CHARTS = DashboardChartSettings.ALL_VISIBLE;
    static final HomeMenuSettings HOME_MENUS = HomeMenuSettings.ALL_VISIBLE;
    static final String MINIPROGRAM_MIN_VERSION = "";

    private SettingDefaults() {
    }
}
