package com.yunhefc.fixedgroup.domain;

import java.math.BigDecimal;

/**
 * 球员季度统计快照：出勤 present/total/rate、星级、胜率、进球、助攻与三级位置。
 *
 * <p>{@code winRate} 为空表示窗口内没有可计入胜率的队内赛出场，排序按 0 处理。
 */
public record FixedGroupPlayerStat(
        Long playerId,
        int attendancePresent,
        int attendanceTotal,
        BigDecimal attendanceRate,
        BigDecimal star,
        BigDecimal winRate,
        int goals,
        int assists,
        int position,
        Integer secondaryPosition,
        Integer thirdPosition) {

    public int goalsPlusAssists() {
        return goals + assists;
    }

    public boolean hasValidPositions() {
        return FixedGroupRules.hasValidPositions(position, secondaryPosition, thirdPosition);
    }

    public boolean hasCompleteThreePositions() {
        return FixedGroupRules.hasCompleteThreePositions(position, secondaryPosition, thirdPosition);
    }
}
