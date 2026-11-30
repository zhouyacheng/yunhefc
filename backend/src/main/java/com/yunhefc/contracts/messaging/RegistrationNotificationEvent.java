package com.yunhefc.contracts.messaging;

/**
 * 报名成功与候补递补共用的通知事件载荷：前者对应 {@link EventTypes#REGISTRATION_CONFIRMED}，
 * 后者对应 {@link EventTypes#WAITLIST_PROMOTED}，经 Outbox 通知通道投递。
 * 赛季场次字段为后续追加，旧消息缺失时消费端省略场次前缀。
 */
public record RegistrationNotificationEvent(
        Long userId,
        Long matchId,
        String matchTitle,
        String season,
        Integer seasonMatchNo,
        Integer totalMatchNo) {
}
