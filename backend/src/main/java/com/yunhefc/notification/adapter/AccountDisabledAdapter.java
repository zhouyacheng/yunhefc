package com.yunhefc.notification.adapter;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 账号注销只发给本人，ref_type=USER。 */
@Component
public class AccountDisabledAdapter extends NotificationAdapter<AccountDisabledAdapter.Payload> {

    @Override
    public String eventType() {
        return EventTypes.ACCOUNT_DISABLED;
    }

    @Override
    protected Class<Payload> payloadType() {
        return Payload.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, Payload payload) {
        return List.of(payload.userId());
    }

    @Override
    protected Notification build(NotificationEvent event, Payload payload, Long userId) {
        return notification(userId, NotificationType.ACCOUNT_DISABLED, "账号已注销",
                "你的账号已被管理员注销，历史数据将保留",
                "USER", payload.userId());
    }

    /** actorUserId 由生产端附带，通知不消费。 */
    public record Payload(Long userId) {
    }
}
