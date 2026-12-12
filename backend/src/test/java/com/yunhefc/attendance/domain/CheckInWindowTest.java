package com.yunhefc.attendance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import com.yunhefc.common.time.ShanghaiTime;

class CheckInWindowTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Test
    void opensAtMatchDayStartAndClosesAtEndOfMatchDay() {
        LocalDateTime start = at("2026-11-15T20:00:00");
        LocalDateTime deadline = at("2026-11-14T20:00:00");
        LocalDateTime lock = at("2026-11-14T20:01:00");

        assertThat(CheckInWindow.opensAt(start, deadline, lock)).isEqualTo(at("2026-11-15T00:00:00"));
        assertThat(CheckInWindow.closesAt(start)).isEqualTo(at("2026-11-16T00:00:00"));
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-14T23:59:59"))).isFalse();
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-15T00:00:00"))).isTrue();
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-15T23:59:59"))).isTrue();
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-16T00:00:00"))).isFalse();
    }

    @Test
    void opensAtMatchDayStartWhenDeadlineAndLockArePreviousDay() {
        LocalDateTime start = at("2026-11-16T01:30:00");
        LocalDateTime deadline = at("2026-11-15T20:00:00");
        LocalDateTime lock = at("2026-11-15T20:01:00");

        assertThat(CheckInWindow.opensAt(start, deadline, lock)).isEqualTo(at("2026-11-16T00:00:00"));
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-15T23:59:59"))).isFalse();
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-16T00:00:00"))).isTrue();
    }

    @Test
    void earlyMorningMatchNeverOpensBeforeSignupDeadlineAndLock() {
        LocalDateTime start = at("2026-11-16T01:30:00");
        LocalDateTime deadline = at("2026-11-16T00:00:00");
        LocalDateTime lock = at("2026-11-16T01:00:00");

        // 比赛当天 00:00 早于报名截止与锁定，窗口顺延到锁定时刻（历史数据防御）。
        assertThat(CheckInWindow.opensAt(start, deadline, lock)).isEqualTo(at("2026-11-16T01:00:00"));
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-16T00:59:59"))).isFalse();
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-16T01:00:00"))).isTrue();
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-16T23:00:00"))).isTrue();
    }

    @Test
    void signupDeadlineLaterThanLockDefersOpening() {
        LocalDateTime start = at("2026-11-15T20:00:00");
        LocalDateTime deadline = at("2026-11-15T13:00:00");
        LocalDateTime lock = at("2026-11-15T12:00:00");

        assertThat(CheckInWindow.opensAt(start, deadline, lock)).isEqualTo(at("2026-11-15T13:00:00"));
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-15T12:59:59"))).isFalse();
        assertThat(CheckInWindow.isOpen(start, deadline, lock, at("2026-11-15T13:00:00"))).isTrue();
    }

    private static LocalDateTime at(String localDateTime) {
        return ShanghaiTime.parseLenient(localDateTime);
    }
}
