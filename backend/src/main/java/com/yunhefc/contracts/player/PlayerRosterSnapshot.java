package com.yunhefc.contracts.player;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 季度固定小组用的在册球员读模型：正式且账号 ACTIVE。
 *
 * <p>{@code joinedAt} 为球员建档时间，用于固定小组机动池动态补入（P-195：建档日期不晚于周期季度末）；空值按在册处理。
 */
public record PlayerRosterSnapshot(
        Long id,
        BigDecimal skill,
        int position,
        Integer secondaryPosition,
        Integer thirdPosition,
        LocalDateTime joinedAt) {
}
