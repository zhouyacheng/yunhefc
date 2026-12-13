package com.yunhefc.contracts.stats;

/**
 * 某赛季全队进球/助攻汇总（看板 DBD-01 使用）。
 */
public record SeasonGoalsAssists(String season, int goals, int assists) {
}
