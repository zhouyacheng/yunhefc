package com.yunhefc.notification.application;

import com.yunhefc.common.security.ContentPermissions;
import com.yunhefc.contracts.content.ContentRefTypes;
import com.yunhefc.contracts.messaging.ContentReportedEvent;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 内容举报只通知持 content:delete:any 的正常账号；ref_type 指向被举报的动态或照片，
 * refId 由内容域给出通知落点（动态 ID 或照片所属相册 ID）。
 */
@Component
@RequiredArgsConstructor
public class ContentReportedAdapter extends NotificationAdapter<ContentReportedEvent> {

    private final UserAccountReadPort userAccountReadPort;

    @Override
    public String eventType() {
        return EventTypes.CONTENT_REPORTED;
    }

    @Override
    protected Class<ContentReportedEvent> payloadType() {
        return ContentReportedEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, ContentReportedEvent payload) {
        return List.copyOf(userAccountReadPort
                .findActiveUserIdsByPermission(event.teamId(), ContentPermissions.DELETE_ANY));
    }

    @Override
    protected Notification build(NotificationEvent event, ContentReportedEvent payload,
                                 Long userId) {
        boolean photo = ContentRefTypes.PHOTO.equals(event.aggregateType());
        String reason = payload.reason() == null ? "" : payload.reason();
        return notification(userId, NotificationType.CONTENT_REPORTED, "内容举报",
                (photo ? "有球员举报了一张照片" : "有球员举报了一条动态")
                        + (reason.isBlank() ? "" : "：" + reason),
                event.aggregateType(), payload.refId());
    }
}
