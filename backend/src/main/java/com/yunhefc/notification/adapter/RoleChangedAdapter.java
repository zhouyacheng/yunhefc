package com.yunhefc.notification.adapter;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

import java.util.List;

/** 角色变更只发给本人，ref_type=USER。 */
@Component
public class RoleChangedAdapter extends NotificationAdapter<RoleChangedAdapter.Payload> {

    @Override
    public String eventType() {
        return EventTypes.ROLE_CHANGED;
    }

    @Override
    protected Class<Payload> payloadType() {
        return Payload.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, Payload payload) {
        return List.of(payload.userId());
    }

    @Override
    protected Notification build(NotificationEvent event, Payload payload, Long userId) {
        String roles = payload.roles() == null ? "" : payload.roles().toString();
        return notification(userId, NotificationType.ROLE_CHANGED, "角色变更",
                "你的角色已更新：" + roles,
                "USER", payload.userId());
    }

    /** actorUserId 由生产端附带，通知不消费。 */
    public record Payload(Long userId, List<String> roles) {
    }
}
