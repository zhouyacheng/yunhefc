package com.yunhefc.contracts.player;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 季度统计用的在册球员读模型：正式且账号 ACTIVE。
 *
 * <p>{@code joinedAt} 为球员建档时间，用于「在册期间」口径；空值按统计窗口起点处理。
 */
public record PlayerRosterSnapshot(
        Long id,
        BigDecimal skill,
        int position,
        Integer secondaryPosition,
        Integer thirdPosition,
        LocalDateTime joinedAt) {
}
