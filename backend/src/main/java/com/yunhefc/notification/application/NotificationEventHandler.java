package com.yunhefc.notification.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.NotificationEventSink;
import com.yunhefc.infra.outbox.ConsumedEventMapper;
import com.yunhefc.infra.outbox.OutboxMessage;
import com.yunhefc.notification.adapter.NotificationEvent;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.infrastructure.NotificationMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 通知事件处理器：去重后按事件类型交给 {@link NotificationAdapterRegistry} 选中的 adapter，
 * 统一执行「受众 → 逐人构造 → 批量落库」；新增类型只需新增 adapter。
 */
@Service
@RequiredArgsConstructor
public class NotificationEventHandler implements NotificationEventSink {

    public static final String GROUP = "yunhefc-notification";

    private static final Logger log = LoggerFactory.getLogger(NotificationEventHandler.class);

    private final NotificationMapper notificationMapper;
    private final ConsumedEventMapper consumedEventMapper;
    private final NotificationAdapterRegistry adapterRegistry;
    private final ObjectMapper objectMapper;

    @Transactional
    public void apply(String message, String channel, int partition, long offset) {
        try {
            OutboxMessage event = objectMapper.readValue(message, OutboxMessage.class);
            if (event.eventType() == null
                    || !EventTypes.NOTIFICATION_EVENTS.contains(event.eventType())) {
                return;
            }
            if (consumedEventMapper.tryInsert(GROUP, event.eventId(), channel, partition, offset) == 0) {
                return;
            }
            List<Notification> notifications = adapterRegistry
                    .require(event.eventType())
                    .notifications(new NotificationEvent(event, objectMapper));
            if (!notifications.isEmpty()) {
                notificationMapper.insertBatch(notifications);
            }
        } catch (Exception ex) {
            log.error("notification event handling failed, channel={}, partition={}, offset={}",
                    channel, partition, offset, ex);
            throw new IllegalStateException("处理通知事件失败", ex);
        }
    }
}
