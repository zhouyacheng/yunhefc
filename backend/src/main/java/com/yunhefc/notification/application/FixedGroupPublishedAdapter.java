package com.yunhefc.notification.application;

import com.yunhefc.common.security.FixedGroupPermissions;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.FixedGroupPublishedEvent;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 固定小组公示向全体持 fixedgroup:view:any 的正常账号广播 17；ref_type=FIXED_GROUP 落公示页（P-191）。
 */
@Component
@RequiredArgsConstructor
public class FixedGroupPublishedAdapter extends NotificationAdapter<FixedGroupPublishedEvent> {

    private final UserAccountReadPort userAccountReadPort;

    @Override
    public String eventType() {
        return EventTypes.FIXED_GROUP_PUBLISHED;
    }

    @Override
    protected Class<FixedGroupPublishedEvent> payloadType() {
        return FixedGroupPublishedEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, FixedGroupPublishedEvent payload) {
        return List.copyOf(userAccountReadPort
                .findActiveUserIdsByPermission(event.teamId(), FixedGroupPermissions.VIEW_ANY));
    }

    @Override
    protected Notification build(NotificationEvent event, FixedGroupPublishedEvent payload, Long userId) {
        return notification(userId, NotificationType.FIXED_GROUP_PUBLISHED, "固定小组已公示",
                "「" + payload.quarter() + "」季度固定小组已公示，可在球队页查看分组。",
                "FIXED_GROUP", payload.cycleId());
    }
}
