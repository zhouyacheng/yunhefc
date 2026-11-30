package com.yunhefc.contracts.messaging;

/**
 * 账号审核通过事件载荷：只通知账号本人；{@code actorUserId} 为操作管理员。
 */
public record AccountApprovedEvent(
        Long userId,
        Long actorUserId) {
}
