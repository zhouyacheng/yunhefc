package com.yunhefc.contracts.messaging;

/**
 * FGR-06 公示事件载荷（P-191）：向正式球员与管理员广播 17-固定小组公示；
 * 事件类型见 {@link EventTypes#FIXED_GROUP_PUBLISHED}，经 Outbox 通知通道投递。
 */
public record FixedGroupPublishedEvent(
        Long cycleId,
        String quarter) {
}
