package com.yunhefc.match.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.settings.MatchDeadlineSettings;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 比赛时间规则：时长 2–4 小时，开赛晚于当天 01:00，截止/锁定按开赛前一天配置时刻推导（默认 20:00 / 20:01）。
 */
public final class MatchTimeRules {

    /** 开赛时间下限（当天 01:00 之后）。 */
    private static final LocalTime START_LOWER_BOUND = LocalTime.of(1, 0);
    private static final Duration MIN_DURATION = Duration.ofHours(2);
    private static final Duration MAX_DURATION = Duration.ofHours(4);

    private MatchTimeRules() {
    }

    public static Schedule validateAndDerive(LocalDateTime startAt, LocalDateTime endAt,
                                             MatchDeadlineSettings deadlineTimes) {
        if (startAt == null || endAt == null) {
            throw violation("开始/结束时间不能为空");
        }
        Duration duration = Duration.between(startAt, endAt);
        if (duration.compareTo(MIN_DURATION) < 0 || duration.compareTo(MAX_DURATION) > 0) {
            throw violation("开始/结束时间相差必须为 2–4 小时");
        }
        LocalDate matchDay = startAt.toLocalDate();
        if (!startAt.toLocalTime().isAfter(START_LOWER_BOUND)) {
            throw violation("开赛时间必须晚于当天 01:00");
        }
        LocalDate deadlineDay = matchDay.minusDays(1);
        LocalDateTime signupDeadline = deadlineDay.atTime(deadlineTimes.signupDeadlineLocalTime());
        LocalDateTime cancelLock = deadlineDay.atTime(deadlineTimes.cancelLockLocalTime());
        return new Schedule(startAt, endAt, signupDeadline, cancelLock);
    }

    /** 单场报名截止/锁定校验：截止不得晚于锁定，锁定必须早于开赛。 */
    public static void validateDeadlines(LocalDateTime startAt,
                                         LocalDateTime signupDeadline,
                                         LocalDateTime cancelLock) {
        if (startAt == null || signupDeadline == null || cancelLock == null) {
            throw violation("开始/截止/锁定时间不能为空");
        }
        if (signupDeadline.isAfter(cancelLock)) {
            throw violation("报名截止时间不能晚于报名锁定时间");
        }
        if (!cancelLock.isBefore(startAt)) {
            throw violation("报名锁定时间必须早于开赛时间");
        }
    }

    private static BusinessException violation(String message) {
        return new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, message);
    }

    public record Schedule(LocalDateTime startAt, LocalDateTime endAt, LocalDateTime signupDeadline, LocalDateTime cancelLock) {
    }
}
