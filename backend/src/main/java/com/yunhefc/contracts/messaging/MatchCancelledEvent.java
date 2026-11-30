package com.yunhefc.contracts.messaging;

/**
 * 比赛取消事件载荷：向比赛当前全部有效报名者广播 8-比赛取消。
 */
public record MatchCancelledEvent(
        Long matchId,
        String matchTitle,
        String reason) {
}
