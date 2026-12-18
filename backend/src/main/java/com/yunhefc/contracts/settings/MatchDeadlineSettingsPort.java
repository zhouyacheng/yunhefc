package com.yunhefc.contracts.settings;

/**
 * 比赛报名截止/锁定时刻配置的只读端口；配置缺失或非法时回落默认 20:00 / 20:01。
 */
public interface MatchDeadlineSettingsPort {

    MatchDeadlineSettings load(Long teamId);
}
