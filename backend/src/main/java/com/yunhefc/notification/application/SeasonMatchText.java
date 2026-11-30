package com.yunhefc.notification.application;

import com.yunhefc.contracts.messaging.RegistrationNotificationEvent;

/**
 * 赛程场次前缀（末尾带空格），如“2026赛季第5场（累计5场） ”；旧载荷缺字段时省略，避免重放出残缺文案。
 */
final class SeasonMatchText {

    private SeasonMatchText() {
    }

    static String of(RegistrationNotificationEvent event) {
        if (event.season() == null || event.seasonMatchNo() == null
                || event.totalMatchNo() == null) {
            return "";
        }
        return event.season() + "赛季第" + event.seasonMatchNo()
                + "场（累计" + event.totalMatchNo() + "场） ";
    }
}
