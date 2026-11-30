package com.yunhefc.contracts.messaging;

import java.util.List;

/**
 * 角色变更事件载荷：只通知账号本人；{@code roles} 为变更后角色码，
 * {@code actorUserId} 为操作管理员。
 */
public record RoleChangedEvent(
        Long userId,
        List<String> roles,
        Long actorUserId) {
}
