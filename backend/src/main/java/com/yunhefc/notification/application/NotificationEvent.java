package com.yunhefc.notification.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.infra.outbox.OutboxMessage;

/**
 * 一条通知事件的处理上下文：信封元数据 + 按 adapter 声明的类型解析载荷。
 * 载荷记录与生产端共用同一份 JSON schema，adapter 只声明自己认识的那一种。
 */
public final class NotificationEvent {

    private final OutboxMessage message;
    private final ObjectMapper objectMapper;

    public NotificationEvent(OutboxMessage message, ObjectMapper objectMapper) {
        this.message = message;
        this.objectMapper = objectMapper;
    }

    public Long teamId() {
        return message.teamId();
    }

    /** 生产端写入的事件聚合类型，内容举报等事件据此决定通知落点类型。 */
    public String aggregateType() {
        return message.aggregateType();
    }

    public <P> P payload(Class<P> type) {
        try {
            return objectMapper.readValue(message.payload(), type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("无法解析通知事件载荷: " + message.eventType(), ex);
        }
    }
}
