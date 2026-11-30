package com.yunhefc.notification.adapter;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 候补递补只发给被递补者本人，ref_type=MATCH。 */
@Component
public class WaitlistPromotedAdapter extends NotificationAdapter<MatchRegistrationPayload> {

    @Override
    public String eventType() {
        return EventTypes.WAITLIST_PROMOTED;
    }

    @Override
    protected Class<MatchRegistrationPayload> payloadType() {
        return MatchRegistrationPayload.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, MatchRegistrationPayload payload) {
        return List.of(payload.userId());
    }

    @Override
    protected Notification build(NotificationEvent event, MatchRegistrationPayload payload,
                                 Long userId) {
        return notification(userId, NotificationType.WAITLIST_PROMOTED, "候补递补成功",
                "你已递补为「" + payload.seasonMatchText() + payload.matchTitle()
                        + "」的正式报名，请留意赛前通知。",
                "MATCH", payload.matchId());
    }
}
