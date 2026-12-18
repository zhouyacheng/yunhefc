package com.yunhefc.match.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.settings.MatchDeadlineSettings;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;

class MatchTimeRulesTest {

    @Test
    void acceptsTwoToFourHourDurationsInclusive() {
        LocalDateTime start = local("2026-12-01T20:00:00");

        assertThat(derive(start, start.plus(Duration.ofHours(2))).endAt())
                .isEqualTo(start.plus(Duration.ofHours(2)));
        assertThat(derive(start, start.plus(Duration.ofHours(4))).endAt())
                .isEqualTo(start.plus(Duration.ofHours(4)));
    }

    @Test
    void rejectsDurationsOutsideTwoToFourHours() {
        LocalDateTime start = local("2026-12-01T20:00:00");

        assertRuleViolation(start, start.plus(Duration.ofHours(2)).minusNanos(1_000_000));
        assertRuleViolation(start, start.plus(Duration.ofHours(4)).plusNanos(1_000_000));
        assertRuleViolation(start, start);
    }

    @Test
    void startMustBeStrictlyAfterOneOClock() {
        LocalDateTime oneOClock = local("2026-12-01T01:00:00");
        LocalDateTime justAfter = oneOClock
                .toLocalDate().atTime(LocalTime.of(1, 0, 0, 1))
                ;

        assertRuleViolation(local("2026-12-01T00:30:00"), local("2026-12-01T02:30:00"));
        assertRuleViolation(oneOClock, oneOClock.plus(Duration.ofHours(2)));
        assertThat(derive(justAfter, justAfter.plus(Duration.ofHours(2)))
                .signupDeadline()).isEqualTo(local("2026-11-30T20:00:00"));
    }

    @Test
    void derivesDeadlineAndLockFromPreviousDay() {
        MatchTimeRules.Schedule schedule = derive(
                local("2026-12-01T20:00:00"), local("2026-12-01T22:00:00"));

        assertThat(schedule.signupDeadline()).isEqualTo(local("2026-11-30T20:00:00"));
        assertThat(schedule.cancelLock()).isEqualTo(local("2026-11-30T20:01:00"));
    }

    @Test
    void derivesDeadlineAndLockFromConfiguredTimes() {
        MatchTimeRules.Schedule schedule = MatchTimeRules.validateAndDerive(
                local("2026-12-01T20:00:00"), local("2026-12-01T22:00:00"),
                new MatchDeadlineSettings("19:15", "19:45"));

        assertThat(schedule.signupDeadline()).isEqualTo(local("2026-11-30T19:15:00"));
        assertThat(schedule.cancelLock()).isEqualTo(local("2026-11-30T19:45:00"));
    }

    @Test
    void matchDeadlineSettingsRejectInvalidValuesAtConstruction() {
        assertThatThrownBy(() -> new MatchDeadlineSettings("21:00", "19:00"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> new MatchDeadlineSettings("7:00", "19:00"))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThat(new MatchDeadlineSettings("20:00", "20:00").signupDeadlineLocalTime())
                .isEqualTo(LocalTime.of(20, 0));
    }

    @Test
    void explicitDeadlinesMustRespectDeadlineLockAndStartOrder() {
        LocalDateTime start = local("2026-12-01T20:00:00");

        MatchTimeRules.validateDeadlines(start,
                local("2026-12-01T18:00:00"), local("2026-12-01T18:00:00"));
        assertThatThrownBy(() -> MatchTimeRules.validateDeadlines(start,
                local("2026-12-01T18:01:00"), local("2026-12-01T18:00:00")))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION));
        assertThatThrownBy(() -> MatchTimeRules.validateDeadlines(start,
                local("2026-12-01T19:00:00"), start))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION));
    }

    private MatchTimeRules.Schedule derive(LocalDateTime start, LocalDateTime end) {
        return MatchTimeRules.validateAndDerive(start, end, MatchDeadlineSettings.DEFAULT);
    }

    private void assertRuleViolation(LocalDateTime start, LocalDateTime end) {
        assertThatThrownBy(() -> derive(start, end))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION));
    }

    private LocalDateTime local(String localDateTime) {
        return ShanghaiTime.parseLenient(localDateTime);
    }
}
