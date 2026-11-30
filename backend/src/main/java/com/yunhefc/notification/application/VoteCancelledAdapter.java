package com.yunhefc.notification.application;

import com.yunhefc.common.security.VotePermissions;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.VoteCancelledEvent;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 投票取消向全体持 vote:view:any 的正常账号广播 16，ref_type=VOTE。 */
@Component
@RequiredArgsConstructor
public class VoteCancelledAdapter extends NotificationAdapter<VoteCancelledEvent> {

    private final UserAccountReadPort userAccountReadPort;

    @Override
    public String eventType() {
        return EventTypes.VOTE_CANCELLED;
    }

    @Override
    protected Class<VoteCancelledEvent> payloadType() {
        return VoteCancelledEvent.class;
    }

    @Override
    protected List<Long> recipients(NotificationEvent event, VoteCancelledEvent payload) {
        return List.copyOf(userAccountReadPort
                .findActiveUserIdsByPermission(event.teamId(), VotePermissions.VIEW_ANY));
    }

    @Override
    protected Notification build(NotificationEvent event, VoteCancelledEvent payload, Long userId) {
        return notification(userId, NotificationType.VOTE_CANCELLED, "投票取消",
                "「" + payload.voteTitle() + "」已取消",
                "VOTE", payload.voteId());
    }
}
