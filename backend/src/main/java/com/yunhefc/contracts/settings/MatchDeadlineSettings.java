package com.yunhefc.contracts.settings;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.time.ClockTime;

import java.time.LocalTime;

/**
 * 比赛报名截止与锁定时刻配置（开赛前一天 HH:mm，P-237）；构造即校验格式与先后顺序。
 */
public record MatchDeadlineSettings(String signupDeadlineTime, String cancelLockTime) {

    public static final String DEFAULT_SIGNUP_DEADLINE_TIME = "20:00";
    public static final String DEFAULT_CANCEL_LOCK_TIME = "20:01";
    public static final MatchDeadlineSettings DEFAULT =
            new MatchDeadlineSettings(DEFAULT_SIGNUP_DEADLINE_TIME, DEFAULT_CANCEL_LOCK_TIME);

    public MatchDeadlineSettings {
        ClockTime deadline = deadlineClock(signupDeadlineTime);
        ClockTime lock = lockClock(cancelLockTime);
        if (deadline.isAfter(lock)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "报名截止时刻不能晚于报名锁定时刻");
        }
    }

    public LocalTime signupDeadlineLocalTime() {
        return deadlineClock(signupDeadlineTime).toLocalTime();
    }

    public LocalTime cancelLockLocalTime() {
        return lockClock(cancelLockTime).toLocalTime();
    }

    private static ClockTime deadlineClock(String value) {
        return ClockTime.parse(value)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "报名截止时刻必须为 HH:mm 格式"));
    }

    private static ClockTime lockClock(String value) {
        return ClockTime.parse(value)
                .orElseThrow(() -> new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "报名锁定时刻必须为 HH:mm 格式"));
    }
}
