package com.yunhefc.grouping.domain;

import java.math.BigDecimal;

/**
 * 通过名单、球员与账号过滤后的分组候选。
 */
public record GroupingCandidate(
        Long playerId,
        String name,
        Integer jersey,
        int position,
        BigDecimal skill,
        Integer secondaryPosition,
        Integer thirdPosition) {

    /** 兼容未携带副位置的历史构造（默认策略与既有测试）。 */
    public GroupingCandidate(Long playerId, String name, Integer jersey, int position, BigDecimal skill) {
        this(playerId, name, jersey, position, skill, null, null);
    }
}
