package com.yunhefc.contracts.activity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 跨模块读取的活动分享封面数据快照；signupOpen 由活动域按报名窗口与名额判定。
 */
public record ActivityShareCoverSnapshot(
        Long id,
        String title,
        LocalDateTime startAt,
        LocalDateTime endAt,
        String location,
        LocalDateTime signupDeadline,
        int signupCount,
        Integer capacity,
        BigDecimal costPerPerson,
        boolean signupOpen) {
}
