package com.yunhefc.settings.application;

/**
 * system_setting 配置键；写入侧与读取侧共用，避免键名漂移。
 */
final class SettingsKeys {

    static final String MAX_PLAYERS = "registration.maxPlayers";
    static final String MAX_GUESTS = "registration.maxGuests";
    static final String MAX_WAITLIST = "registration.maxWaitlist";
    static final String AUTO_CREATE_MATCH = "match.autoCreateEnabled";
    static final String AUTO_CREATE_TEMPLATE = "match.autoCreateTemplate";
    static final String AUTO_GROUPING = "match.autoGroupingEnabled";
    static final String MATCH_DEADLINE_TIMES = "match.deadlineTimes";
    static final String DASHBOARD_CHARTS = "dashboard.chartVisibility";
    static final String HOME_MENUS = "home.menuVisibility";
    static final String MINIPROGRAM_VERSION = "miniprogram.version";

    static final String TYPE_NUMBER = "NUMBER";
    static final String TYPE_BOOLEAN = "BOOLEAN";
    static final String TYPE_JSON = "JSON";

    private SettingsKeys() {
    }
}
