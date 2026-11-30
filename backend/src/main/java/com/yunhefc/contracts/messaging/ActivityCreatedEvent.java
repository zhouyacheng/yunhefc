package com.yunhefc.contracts.messaging;

import java.time.LocalDateTime;

/**
 * 活动创建事件载荷：向全部正常账号广播 12-活动创建，点击进入活动详情。
 */
public record ActivityCreatedEvent(
        Long activityId,
        String activityTitle,
        LocalDateTime startAt,
        String location) {
}
