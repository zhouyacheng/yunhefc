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
        Integer thirdPosition,
        String remark) {

    /** 仅关心基础档案、不涉及位置与备注的场景。 */
    public static PlayerSnapshot withoutPositionsAndRemark(
            Long id, Long teamId, Long userId, String name, Integer jersey,
            Integer type, Integer position, BigDecimal skill, String avatarUrl) {
        return new PlayerSnapshot(id, teamId, userId, name, jersey, type, position, skill,
                avatarUrl, null, null, null);
    }

    /** 关心第二/第三位置、但不需要备注的场景。 */
    public static PlayerSnapshot withoutRemark(
            Long id, Long teamId, Long userId, String name, Integer jersey,
            Integer type, Integer position, BigDecimal skill, String avatarUrl,
            Integer secondaryPosition, Integer thirdPosition) {
        return new PlayerSnapshot(id, teamId, userId, name, jersey, type, position, skill,
                avatarUrl, secondaryPosition, thirdPosition, null);
    }
}
