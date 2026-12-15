package com.yunhefc.stats.application;

/**
 * 旧系统导入的赛季排行榜基线。
 */
public record StatsImportRow(Long playerId, String season,
                             int appearances, int goals, int assists) {
}
