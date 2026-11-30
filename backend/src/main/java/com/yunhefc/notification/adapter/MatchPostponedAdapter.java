package com.yunhefc.notification.adapter;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.notification.domain.Notification;
import com.yunhefc.notification.domain.NotificationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 赛程变更广播给比赛当前全部有效报名者；报名域只经 contracts 只读端口访问。
 * 延期与重新排期共用本事件，由 {@code rescheduled} 区分文案。
 */
@Component
@RequiredArgsConstructor
public class MatchPostponedAdapter extends NotificationAdapter<MatchPostponedAdapter.Payload> {

    private final RegistrationReadPort registrationReadPort;

    @Override
    public String eventType() {
        return EventTypes.MATCH_POSTPONED;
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
        boolean rescheduled = Boolean.TRUE.equals(payload.rescheduled());
        return notification(userId, NotificationType.MATCH_POSTPONED,
                rescheduled ? "比赛恢复报名" : "比赛延期",
                "「" + payload.matchTitle() + "」已" + (rescheduled ? "重新排期" : "延期")
                        + "至 " + formatTime(payload.startAt()) + "，请留意最新安排。",
                "MATCH", payload.matchId());
    }

    public record Payload(
            Long matchId,
            String matchTitle,
            LocalDateTime startAt,
            Boolean rescheduled) {
    }
}
