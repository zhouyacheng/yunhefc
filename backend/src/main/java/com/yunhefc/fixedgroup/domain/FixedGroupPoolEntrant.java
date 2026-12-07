package com.yunhefc.fixedgroup.domain;

import com.yunhefc.contracts.player.Position;

import java.math.BigDecimal;

/**
 * 已公示周期动态补入机动池的新入队球员：排名、三级位置与当前星级。
 *
 * <p>没有窗口统计快照，补位算法只使用位置与排名。
 */
public record FixedGroupPoolEntrant(
        Long playerId,
        int rankNo,
        Position position,
        Position secondaryPosition,
        Position thirdPosition,
        BigDecimal star) {
}
