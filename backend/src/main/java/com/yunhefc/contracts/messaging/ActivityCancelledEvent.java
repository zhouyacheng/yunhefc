package com.yunhefc.contracts.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 活动取消事件载荷：只通知活动仍有效的报名者；取消原因可选，缺省时不写键。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ActivityCancelledEvent(
        Long activityId,
        String activityTitle,
        String reason) {
}
