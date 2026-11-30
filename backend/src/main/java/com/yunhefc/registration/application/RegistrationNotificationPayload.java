package com.yunhefc.registration.application;

import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.messaging.RegistrationNotificationEvent;

/**
 * 报名域把比赛快照装配为 contracts 事件载荷；报名成功与递补共用同一字段约定。
 */
final class RegistrationNotificationPayload {

    private RegistrationNotificationPayload() {
    }

    static RegistrationNotificationEvent of(MatchSnapshot match, Long userId) {
        return new RegistrationNotificationEvent(
                userId,
                match.id(),
                match.title(),
                match.effectiveSeason(),
                match.seasonMatchNo(),
                match.totalMatchNo());
    }
}
