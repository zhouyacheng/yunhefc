package com.yunhefc.contracts.settings;

/**
 * 自动创建比赛的只读端口；开关缺失配置按开启处理，模板缺失或非法按默认模板处理。
 */
public interface AutoCreateMatchSettingsPort {

    boolean isEnabled(Long teamId);

    AutoCreateMatchTemplate loadTemplate(Long teamId);
}
