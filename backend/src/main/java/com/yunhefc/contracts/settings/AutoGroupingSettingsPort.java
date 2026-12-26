package com.yunhefc.contracts.settings;

/**
 * 自动分组全局开关的只读端口；配置缺失或非法时按开启处理。
 */
public interface AutoGroupingSettingsPort {

    boolean isEnabled(Long teamId);
}
