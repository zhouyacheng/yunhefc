package com.yunhefc.contracts.settings;

/**
 * 自动创建比赛开关的只读端口；缺失配置按开启处理。
 */
public interface AutoCreateMatchSettingsPort {

    boolean isEnabled(Long teamId);
}
