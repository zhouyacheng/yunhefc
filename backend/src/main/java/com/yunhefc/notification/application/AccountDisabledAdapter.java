package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.AccountDisabledEvent;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 账号注销只发给本人，ref_type=USER。 */
@Component
public class AccountDisabledAdapter extends NotificationAdapter<AccountDisabledEvent> {

    @Override
    public String eventType() {
        return EventTypes.ACCOUNT_DISABLED;
    }

    @Override
    protected Class<AccountDisabledEvent> payloadType() {
        return AccountDisabledEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, AccountDisabledEvent payload) {
        return List.of(payload.userId());
    }

    @Override
    protected Notification build(NotificationEvent event, AccountDisabledEvent payload,
                                 Long userId) {
        return notification(userId, NotificationType.ACCOUNT_DISABLED, "账号已注销",
                "你的账号已被管理员注销，历史数据将保留",
                "USER", payload.userId());
    }
}
