package com.yunhefc.contracts.messaging;

/**
 * VOT-09 取消投票事件载荷（P-175）：向全体持 {@code vote:view:any} 的 ACTIVE 用户广播
 * 16-投票取消；事件类型见 {@link EventTypes#VOTE_CANCELLED}，经 Outbox 通知通道投递。
 */
public record VoteCancelledEvent(
        Long voteId,
        String voteTitle) {
}
