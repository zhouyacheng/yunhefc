package com.yunhefc.contracts.messaging;

import java.time.LocalDateTime;

/**
 * VOT-06 发布投票事件载荷（P-175）：向全体持 {@code vote:view:any} 的 ACTIVE 用户广播
 * 15-投票发布；事件类型见 {@link EventTypes#VOTE_CREATED}，经 Outbox 通知通道投递。
 */
public record VoteCreatedEvent(
        Long voteId,
        String voteTitle,
        LocalDateTime deadlineAt) {
}
