package com.yunhefc.notification.adapter;

/**
 * 报名成功与候补递补共用的载荷（生产端 {@code RegistrationNotificationPayload}）；
 * 赛季场次字段为后续追加，旧载荷缺失时省略场次前缀。
 */
public record MatchRegistrationPayload(
        Long userId,
        Long matchId,
        String matchTitle,
        String season,
        Integer seasonMatchNo,
        Integer totalMatchNo) {

    String seasonMatchText() {
        if (season == null || seasonMatchNo == null || totalMatchNo == null) {
            return "";
        }
        return season + "赛季第" + seasonMatchNo + "场（累计" + totalMatchNo + "场） ";
    }
}
