package com.yunhefc.notification.adapter;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 比赛取消广播给当前全部有效报名者，ref_type=MATCH。 */
@Component
@RequiredArgsConstructor
public class MatchCancelledAdapter extends NotificationAdapter<MatchCancelledAdapter.Payload> {

    private final RegistrationReadPort registrationReadPort;

    @Override
    public String eventType() {
        return EventTypes.MATCH_CANCELLED;
    }

    @Override
    protected Class<Payload> payloadType() {
        return Payload.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, Payload payload) {
        return registrationReadPort.findActiveUserIds(event.teamId(), payload.matchId());
    }

    @Override
    protected Notification build(NotificationEvent event, Payload payload, Long userId) {
        String reason = payload.reason() == null ? "" : payload.reason();
        return notification(userId, NotificationType.MATCH_CANCELLED, "比赛取消",
                "「" + payload.matchTitle() + "」已取消：" + reason,
                "MATCH", payload.matchId());
    }

    public record Payload(
            Long matchId,
            String matchTitle,
            String reason) {
    }
}
