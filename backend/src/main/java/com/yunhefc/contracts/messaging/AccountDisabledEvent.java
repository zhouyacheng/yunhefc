package com.yunhefc.contracts.messaging;

/**
 * 账号注销事件载荷：只通知账号本人；{@code actorUserId} 为操作管理员。
 */
public record AccountDisabledEvent(
        Long userId,
        Long actorUserId) {
}
