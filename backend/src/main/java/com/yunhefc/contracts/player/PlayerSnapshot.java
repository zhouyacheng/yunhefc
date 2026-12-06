package com.yunhefc.contracts.player;

import java.math.BigDecimal;

/**
 * 跨模块读取的球员档案快照。
 */
public record PlayerSnapshot(
        Long id,
        Long teamId,
        Long userId,
        String name,
        Integer jersey,
        Integer type,
        Integer position,
        BigDecimal skill,
        // 私有 OSS 原始对象键；读响应由调用方现签 URL。
        String avatarUrl,
        Integer secondaryPosition,
        Integer thirdPosition) {

    /** 兼容不关心副位置的既有调用与测试。 */
    public PlayerSnapshot(Long id, Long teamId, Long userId, String name, Integer jersey,
                          Integer type, Integer position, BigDecimal skill, String avatarUrl) {
        this(id, teamId, userId, name, jersey, type, position, skill, avatarUrl, null, null);
    }
}
