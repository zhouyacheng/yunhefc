package com.yunhefc.fixedgroup.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 季度统计输入：在册球员与生成时冻结的位置/星级来源。
 *
 * <p>{@code joinedAt} 为建档时间，用于从球员加入之日起计算出勤分母。
 */
public record FixedGroupRosterPlayer(
        Long playerId,
        BigDecimal skill,
        int position,
        Integer secondaryPosition,
        Integer thirdPosition,
        LocalDateTime joinedAt) {
}
