package com.yunhefc.match.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 比赛时间规则：时长 2–4 小时，开赛晚于当天 01:00，截止/锁定按开赛前一天推导。
 */
public final class MatchTimeRules {

    /** 开赛时间下限（当天 01:00 之后）。 */
    private static final LocalTime START_LOWER_BOUND = LocalTime.of(1, 0);
    /** 报名截止：开赛前一天 20:00。 */
    private static final LocalTime SIGNUP_DEADLINE_TIME = LocalTime.of(20, 0);
    /** 报名锁定：开赛前一天 20:01，保证 cancelLock < startAt。 */
    private static final LocalTime CANCEL_LOCK_TIME = LocalTime.of(20, 1);
    private static final Duration MIN_DURATION = Duration.ofHours(2);
    private static final Duration MAX_DURATION = Duration.ofHours(4);

    private MatchTimeRules() {
    }

    public static Schedule validateAndDerive(LocalDateTime startAt, LocalDateTime endAt) {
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
        return new Schedule(
                startAt,
                endAt,
                deadlineDay.atTime(SIGNUP_DEADLINE_TIME),
                deadlineDay.atTime(CANCEL_LOCK_TIME));
    }

    private static BusinessException violation(String message) {
        return new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, message);
    }

    public record Schedule(LocalDateTime startAt, LocalDateTime endAt, LocalDateTime signupDeadline, LocalDateTime cancelLock) {
    }
}
