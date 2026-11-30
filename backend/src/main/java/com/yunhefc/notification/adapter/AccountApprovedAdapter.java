package com.yunhefc.notification.adapter;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 账号审核通过只发给本人，ref_type=USER。 */
@Component
public class AccountApprovedAdapter extends NotificationAdapter<AccountApprovedAdapter.Payload> {

    @Override
    public String eventType() {
        return EventTypes.ACCOUNT_APPROVED;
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
        return notification(userId, NotificationType.ACCOUNT_APPROVED, "账号审核通过",
                "你的账号已审核通过，现在可以报名参加比赛",
                "USER", payload.userId());
    }

    /** actorUserId 由生产端附带，通知不消费。 */
    public record Payload(Long userId) {
    }
}
