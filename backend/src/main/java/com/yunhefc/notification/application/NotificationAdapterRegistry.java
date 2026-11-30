package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.adapter.NotificationAdapter;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 通知事件类型 → adapter 的唯一路由表。启动时与 {@link EventTypes#NOTIFICATION_EVENTS}
 * 双向校验：新增事件类型漏写 adapter、或一个类型挂多个 adapter 都直接启动失败。
 */
@Component
@RequiredArgsConstructor
public class NotificationAdapterRegistry {

    private final List<NotificationAdapter<?>> adapters;

    @PostConstruct
    void validate() {
        Set<String> registered = new HashSet<>();
        for (NotificationAdapter<?> adapter : adapters) {
            String eventType = adapter.eventType();
            if (!EventTypes.NOTIFICATION_EVENTS.contains(eventType)) {
                throw new IllegalStateException("通知 adapter 挂载了非通知事件类型: " + eventType);
            }
            if (!registered.add(eventType)) {
                throw new IllegalStateException("通知事件类型存在多个 adapter: " + eventType);
            }
        }
        for (String eventType : EventTypes.NOTIFICATION_EVENTS) {
            if (!registered.contains(eventType)) {
                throw new IllegalStateException("通知事件类型缺少 adapter: " + eventType);
            }
        }
    }

    public NotificationAdapter<?> require(String eventType) {
        return adapters.stream()
                .filter(adapter -> adapter.eventType().equals(eventType))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知通知事件类型: " + eventType));
    }
}
