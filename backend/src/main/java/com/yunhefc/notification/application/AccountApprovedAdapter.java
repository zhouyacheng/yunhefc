package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.AccountApprovedEvent;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 账号审核通过只发给本人，ref_type=USER。 */
@Component
public class AccountApprovedAdapter extends NotificationAdapter<AccountApprovedEvent> {

    @Override
    public String eventType() {
        return EventTypes.ACCOUNT_APPROVED;
    }

    @Override
    protected Class<AccountApprovedEvent> payloadType() {
        return AccountApprovedEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, AccountApprovedEvent payload) {
        return List.of(payload.userId());
    }

    @Override
    protected Notification build(NotificationEvent event, AccountApprovedEvent payload,
                                 Long userId) {
        return notification(userId, NotificationType.ACCOUNT_APPROVED, "账号审核通过",
                "你的账号已审核通过，现在可以报名参加比赛",
                "USER", payload.userId());
    }
}
