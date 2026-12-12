package com.yunhefc.attendance.domain;

import java.time.LocalDateTime;

/**
 * 签到窗口：比赛当天 00:00 起且不早于报名截止与锁定时间，至比赛当天 23:59（Asia/Shanghai 推导）；
 * 由窗口驱动，不按比赛状态开关。
 */
public final class CheckInWindow {

    private CheckInWindow() {
    }

    /**
     * 开放时刻取「比赛当天 00:00」「报名截止」「报名锁定」三者中最晚的；新规则下截止/锁定均在前一天，
     * 保留最晚者作为旧数据与异常数据的防御。
     */
    public static LocalDateTime opensAt(
            LocalDateTime startAt, LocalDateTime signupDeadline, LocalDateTime cancelLock) {
        LocalDateTime openAt = startAt.toLocalDate().atStartOfDay();
        if (signupDeadline != null && openAt.isBefore(signupDeadline)) {
            openAt = signupDeadline;
        }
        if (cancelLock != null && openAt.isBefore(cancelLock)) {
            openAt = cancelLock;
        }
        return openAt;
    }

    /**
     * 比赛当天结束（次日 00:00 Asia/Shanghai），即“当天 23:59”的右开边界。
     */
    public static LocalDateTime closesAt(LocalDateTime startAt) {
        return startAt.toLocalDate().plusDays(1).atStartOfDay();
    }

    public static boolean isOpen(
            LocalDateTime startAt,
            LocalDateTime signupDeadline,
            LocalDateTime cancelLock,
            LocalDateTime now) {
        return !now.isBefore(opensAt(startAt, signupDeadline, cancelLock))
                && now.isBefore(closesAt(startAt));
    }
}
