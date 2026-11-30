package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.ActivityCreatedEvent;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.contracts.security.UserAccountStatusCodes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 活动创建广播全部正常账号；ref_type=ACTIVITY，点击进入活动详情。 */
@Component
@RequiredArgsConstructor
public class ActivityCreatedAdapter extends NotificationAdapter<ActivityCreatedEvent> {

    private final UserAccountReadPort userAccountReadPort;

    @Override
    public String eventType() {
        return EventTypes.ACTIVITY_CREATED;
    }

    @Override
    protected Class<ActivityCreatedEvent> payloadType() {
        return ActivityCreatedEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, ActivityCreatedEvent payload) {
        return List.copyOf(
                userAccountReadPort.findUserIds(UserAccountStatusCodes.ACTIVE, null));
    }

    @Override
    protected Notification build(NotificationEvent event, ActivityCreatedEvent payload,
                                 Long userId) {
        return notification(userId, NotificationType.ACTIVITY_CREATED, "新活动",
                "「" + payload.activityTitle() + "」将于 "
                        + formatTime(payload.startAt()) + " 举行，地点："
                        + payload.location() + "，欢迎报名。",
                "ACTIVITY", payload.activityId());
    }
}
