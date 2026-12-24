package com.yunhefc.contracts.activity;

import java.time.LocalDateTime;

/**
 * 跨模块读取的活动邀请展示快照；供邀请落地页与后台邀请列表展示。
 */
public record ActivityInviteSnapshot(
        Long id,
        String title,
        Integer type,
        String typeLabel,
        LocalDateTime startAt,
        LocalDateTime endAt,
        LocalDateTime signupDeadline,
        int capacity,
        int signupCount,
        String location,
        Integer status,
        String statusLabel) {
}
