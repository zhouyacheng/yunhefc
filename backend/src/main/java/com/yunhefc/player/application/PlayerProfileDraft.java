package com.yunhefc.player.application;

import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.player.Position;

import java.math.BigDecimal;

/** 建档输入：注册与管理员手动新建共用；skill 为空时取 3.00。 */
public record PlayerProfileDraft(
        String name,
        PlayerType type,
        Position position,
        Integer jersey,
        Position secondaryPosition,
        Position thirdPosition,
        String region,
        String remark,
        BigDecimal skill) {
}
