package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.RegistrationNotificationEvent;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 候补递补只发给被递补者本人，ref_type=MATCH。 */
@Component
public class WaitlistPromotedAdapter extends NotificationAdapter<RegistrationNotificationEvent> {

    @Override
    public String eventType() {
        return EventTypes.WAITLIST_PROMOTED;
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
        return notification(userId, NotificationType.WAITLIST_PROMOTED, "候补递补成功",
                "你已递补为「" + SeasonMatchText.of(payload) + payload.matchTitle()
                        + "」的正式报名，请留意赛前通知。",
                "MATCH", payload.matchId());
    }
}
