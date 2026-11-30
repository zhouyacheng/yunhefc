package com.yunhefc.notification.application;

import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 一个通知事件类型一个 adapter：该类型的受众、载荷、文案与 refType 的唯一住所。
 * 广播三步（解析载荷 → 逐收件人构造 → 批量落库）中，前两步由 adapter 声明，
 * 落库由 {@code NotificationEventHandler} 统一执行。
 */
public abstract class NotificationAdapter<P> {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("M月d日 HH:mm");

    public abstract String eventType();

    protected abstract Class<P> payloadType();

    /** 收件人逐人一条通知；空列表表示本事件无需落库。 */
    public final List<Notification> notifications(NotificationEvent event) {
        P payload = event.payload(payloadType());
        return recipients(event, payload).stream()
                .map(userId -> build(event, payload, userId))
                .toList();
    }

    /** 收件人账号 ID；受众规则只在此处声明。 */
    protected abstract List<Long> recipients(NotificationEvent event, P payload);

    /** 单个收件人的通知内容；refType/refId 决定前端落点。 */
    protected abstract Notification build(NotificationEvent event, P payload, Long userId);

    protected static Notification notification(Long userId, NotificationType type, String title,
                                               String body, String refType, Long refId) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setType(type);
        notification.setTitle(title);
        notification.setBody(body);
        notification.setRefType(refType);
        notification.setRefId(refId);
        return notification;
    }

    protected static String formatTime(LocalDateTime time) {
        return TIME_FORMAT.format(time);
    }
}
