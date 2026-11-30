package com.yunhefc.notification.adapter;

import com.yunhefc.contracts.activity.ActivitySignupReadPort;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 活动取消只通知仍有效的报名者；报名域经 contracts 只读端口访问。 */
@Component
@RequiredArgsConstructor
public class ActivityCancelledAdapter extends NotificationAdapter<ActivityCancelledAdapter.Payload> {

    private final ActivitySignupReadPort activitySignupReadPort;

    @Override
    public String eventType() {
        return EventTypes.ACTIVITY_CANCELLED;
    }

    @Override
    protected Class<Payload> payloadType() {
        return Payload.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, Payload payload) {
        return activitySignupReadPort.findActiveUserIds(event.teamId(), payload.activityId());
    }

    @Override
    protected Notification build(NotificationEvent event, Payload payload, Long userId) {
        String reason = payload.reason() == null ? "" : payload.reason();
        return notification(userId, NotificationType.ACTIVITY_CANCELLED, "活动取消",
                reason.isBlank()
                        ? "「" + payload.activityTitle() + "」已取消"
                        : "「" + payload.activityTitle() + "」已取消：" + reason,
                "ACTIVITY", payload.activityId());
    }

    public record Payload(
            Long activityId,
            String activityTitle,
            String reason) {
    }
}
