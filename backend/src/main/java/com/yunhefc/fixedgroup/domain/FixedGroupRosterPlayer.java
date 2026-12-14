package com.yunhefc.fixedgroup.domain;

import java.math.BigDecimal;

/**
 * 季度统计输入：在册球员与生成时冻结的位置/星级来源。
 */
public record FixedGroupRosterPlayer(
        Long playerId,
        BigDecimal skill,
        int position,
        Integer secondaryPosition,
        Integer thirdPosition) {
}
