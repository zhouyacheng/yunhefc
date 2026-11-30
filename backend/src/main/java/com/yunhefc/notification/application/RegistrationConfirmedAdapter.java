package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.RegistrationNotificationEvent;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 报名成功只发给报名本人，ref_type=MATCH。 */
@Component
public class RegistrationConfirmedAdapter extends NotificationAdapter<RegistrationNotificationEvent> {

    @Override
    public String eventType() {
        return EventTypes.REGISTRATION_CONFIRMED;
    }

    @Override
    protected Class<RegistrationNotificationEvent> payloadType() {
        return RegistrationNotificationEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event,
                                    RegistrationNotificationEvent payload) {
        return List.of(payload.userId());
    }

    @Override
    protected Notification build(NotificationEvent event, RegistrationNotificationEvent payload,
                                 Long userId) {
        return notification(userId, NotificationType.REGISTRATION_CONFIRMED, "报名成功",
                "你已成功报名「" + SeasonMatchText.of(payload) + payload.matchTitle()
                        + "」，请留意赛前通知。",
                "MATCH", payload.matchId());
    }
}
