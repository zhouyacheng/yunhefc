package com.yunhefc.notification.application;

import com.yunhefc.common.security.VotePermissions;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.VoteCreatedEvent;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 投票发布向全体持 vote:view:any 的正常账号广播 15；ref_type=VOTE 落投票详情（06 §199）。
 */
@Component
@RequiredArgsConstructor
public class VoteCreatedAdapter extends NotificationAdapter<VoteCreatedEvent> {

    private final UserAccountReadPort userAccountReadPort;

    @Override
    public String eventType() {
        return EventTypes.VOTE_CREATED;
    }

    @Override
    protected Class<VoteCreatedEvent> payloadType() {
        return VoteCreatedEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, VoteCreatedEvent payload) {
        return List.copyOf(userAccountReadPort
                .findActiveUserIdsByPermission(event.teamId(), VotePermissions.VIEW_ANY));
    }

    @Override
    protected Notification build(NotificationEvent event, VoteCreatedEvent payload, Long userId) {
        return notification(userId, NotificationType.VOTE_CREATED, "新投票",
                "「" + payload.voteTitle() + "」已发起投票，截止 "
                        + formatTime(payload.deadlineAt()) + "，欢迎投上一票。",
                "VOTE", payload.voteId());
    }
}
