package com.yunhefc.contracts.messaging;

import java.time.LocalDateTime;

/**
 * 赛程变更事件载荷：向比赛当前全部有效报名者广播 7-比赛延期/恢复报名；
 * 延期与重新排期共用 {@link EventTypes#MATCH_POSTPONED}，由 {@code rescheduled} 区分文案。
 */
public record MatchPostponedEvent(
        Long matchId,
        String matchTitle,
        LocalDateTime startAt,
        boolean rescheduled) {
}
