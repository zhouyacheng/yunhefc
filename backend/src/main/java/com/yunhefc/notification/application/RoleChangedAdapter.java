package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.RoleChangedEvent;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 角色变更只发给本人，ref_type=USER。 */
@Component
public class RoleChangedAdapter extends NotificationAdapter<RoleChangedEvent> {

    @Override
    public String eventType() {
        return EventTypes.ROLE_CHANGED;
    }

    @Override
    protected Class<RoleChangedEvent> payloadType() {
        return RoleChangedEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, RoleChangedEvent payload) {
        return List.of(payload.userId());
    }

    @Override
    protected Notification build(NotificationEvent event, RoleChangedEvent payload, Long userId) {
        String roles = payload.roles() == null ? "" : payload.roles().toString();
        return notification(userId, NotificationType.ROLE_CHANGED, "角色变更",
                "你的角色已更新：" + roles,
                "USER", payload.userId());
    }
}
