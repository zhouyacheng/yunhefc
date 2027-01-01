package com.yunhefc.activity.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.infra.storage.ImageStore;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ActivityDomainTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 20, 18, 0);

    @Test
    void allowsForwardTransitionsReopenAndCancel() {
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.SIGNUP_OPEN, ActivityStatus.SIGNUP_CLOSED)).doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.SIGNUP_OPEN, ActivityStatus.FINISHED)).doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.SIGNUP_CLOSED, ActivityStatus.FINISHED)).doesNotThrowAnyException();
        // 报名截止可恢复为报名中（P-111）。
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.SIGNUP_CLOSED, ActivityStatus.SIGNUP_OPEN)).doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.SIGNUP_OPEN, ActivityStatus.CANCELLED)).doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.SIGNUP_CLOSED, ActivityStatus.CANCELLED)).doesNotThrowAnyException();
        // 已结束可重新开放（P-110），已取消可恢复（P-114）。
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.FINISHED, ActivityStatus.SIGNUP_OPEN)).doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.FINISHED, ActivityStatus.SIGNUP_CLOSED)).doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.CANCELLED, ActivityStatus.SIGNUP_OPEN)).doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireTransition(
                ActivityStatus.CANCELLED, ActivityStatus.SIGNUP_CLOSED)).doesNotThrowAnyException();
    }

    @Test
    void rejectsIllegalTransitionsAndSameState() {
        assertStateConflict(ActivityStatus.CANCELLED, ActivityStatus.FINISHED);
        assertStateConflict(ActivityStatus.CANCELLED, ActivityStatus.CANCELLED);
        assertStateConflict(ActivityStatus.FINISHED, ActivityStatus.CANCELLED);
        assertStateConflict(ActivityStatus.FINISHED, ActivityStatus.FINISHED);
        assertStateConflict(ActivityStatus.SIGNUP_OPEN, ActivityStatus.SIGNUP_OPEN);
        assertStateConflict(ActivityStatus.SIGNUP_CLOSED, ActivityStatus.SIGNUP_CLOSED);
    }

    @Test
    void onlySignupOpenAndClosedAllowSignupRemoval() {
        assertThatCode(() -> ActivityStatusMachine.requireRemovableSignup(ActivityStatus.SIGNUP_OPEN))
                .doesNotThrowAnyException();
        assertThatCode(() -> ActivityStatusMachine.requireRemovableSignup(ActivityStatus.SIGNUP_CLOSED))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ActivityStatusMachine.requireRemovableSignup(ActivityStatus.FINISHED))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).errorCode())
                .isEqualTo(ErrorCode.ACTIVITY_STATE_CONFLICT);
        assertThatThrownBy(() -> ActivityStatusMachine.requireRemovableSignup(ActivityStatus.CANCELLED))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void validatesCrossFieldRules() {
        assertThatCode(() -> ActivityRules.validateSchedule(START, START.plusHours(2),
                START.minusHours(1))).doesNotThrowAnyException();
        assertViolation("endAt", () -> ActivityRules.validateSchedule(START, START, START));
        assertViolation("signupDeadline", () -> ActivityRules.validateSchedule(START, null,
                START.plusMinutes(1)));
        assertViolation("capacity", () -> ActivityRules.validateCapacity(null));
        assertViolation("capacity", () -> ActivityRules.validateCapacity(0));
        assertViolation("capacity", () -> ActivityRules.validateCapacity(65536));
        assertViolation("costPerPerson", () -> ActivityRules.validateCost(new BigDecimal("1.234")));
        assertViolation("costPerPerson", () -> ActivityRules.validateCost(new BigDecimal("-0.01")));
        assertViolation("locationImageKeys", () -> ActivityRules.validateImageKeys(
                List.of("avatar/1/x.jpg"), ActivityDomainTest::issuedActivityKey));
        assertViolation("locationImageKeys", () -> ActivityRules.validateImageKeys(
                List.of("activity/1/abc.jpg"), ActivityDomainTest::issuedActivityKey));
        String validKey = "activity/12/01JABCDEFGHJKMNPQRSTVWXYZ0.png";
        assertThatCode(() -> ActivityRules.validateImageKeys(List.of(validKey),
                ActivityDomainTest::issuedActivityKey)).doesNotThrowAnyException();
        assertViolation("locationImageKeys", () -> ActivityRules.validateImageKeys(
                List.of(validKey, validKey), ActivityDomainTest::issuedActivityKey));
        assertViolation("locationImageKeys", () -> ActivityRules.validateImageKeys(
                List.of(validKey, validKey, validKey, validKey, validKey, validKey,
                        validKey, validKey, validKey, validKey, validKey),
                ActivityDomainTest::issuedActivityKey));
        assertViolation("locationImageKeys", () -> ActivityRules.validateImageKeysPresent(
                null, ActivityDomainTest::issuedActivityKey));
        assertThatCode(() -> ActivityRules.validateImageKeysPresent(List.of(),
                ActivityDomainTest::issuedActivityKey)).doesNotThrowAnyException();
    }

    /** 键布局判定走真实 seam（infra.storage.ImageStoreTest 另有穷举）。 */
    private static boolean issuedActivityKey(String objectKey) {
        return ImageStore.issuedUnder(objectKey, "activity");
    }

    @Test
    void signupOpenRequiresOpenStatusDeadlineAndCapacity() {
        TeamActivity activity = activity(ActivityStatus.SIGNUP_OPEN, START, 2);
        LocalDateTime beforeDeadline = START.minusHours(1);
        assertThat(ActivityRules.signupOpen(activity, 1, beforeDeadline)).isTrue();
        assertThat(ActivityRules.signupOpen(activity, 2, beforeDeadline)).isFalse();
        assertThat(ActivityRules.signupOpen(activity, 0, START.minusSeconds(1))).isTrue();
        assertThat(ActivityRules.signupOpen(activity, 0, START)).isFalse();
        activity.setStatus(ActivityStatus.SIGNUP_CLOSED);
        assertThat(ActivityRules.signupOpen(activity, 0, beforeDeadline)).isFalse();
    }

    @Test
    void autoTargetAdvancesByDeadlineAndEndBoundary() {
        LocalDateTime deadline = START.minusHours(1);
        LocalDateTime end = START.plusHours(2);
        // 未到报名截止：保持报名中。
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_OPEN, START, end, deadline), deadline.minusSeconds(1)))
                .isEqualTo(ActivityStatus.SIGNUP_OPEN);
        // 到达报名截止边界：报名中 → 报名截止。
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_OPEN, START, end, deadline), deadline))
                .isEqualTo(ActivityStatus.SIGNUP_CLOSED);
        // 报名截止状态在结束前保持不变（不回退）。
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_CLOSED, START, end, deadline), deadline))
                .isEqualTo(ActivityStatus.SIGNUP_CLOSED);
        // 到达结束边界：报名中/报名截止 → 已结束；已过截止与结束直接追平到已结束。
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_OPEN, START, end, deadline), end))
                .isEqualTo(ActivityStatus.FINISHED);
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_CLOSED, START, end, deadline), end))
                .isEqualTo(ActivityStatus.FINISHED);
        // endAt 为空时以 startAt 作为结束边界。
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_CLOSED, START, null, deadline), START))
                .isEqualTo(ActivityStatus.FINISHED);
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_CLOSED, START, null, deadline), START.minusSeconds(1)))
                .isEqualTo(ActivityStatus.SIGNUP_CLOSED);
        // signupDeadline 缺失时按无截止边界处理，不空指针（列 NOT NULL，仅防御）。
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.SIGNUP_OPEN, START, end, null), deadline.minusSeconds(1)))
                .isEqualTo(ActivityStatus.SIGNUP_OPEN);
        // 已结束与已取消不自动流转（管理员手动重开后可再次按时间追平）。
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.FINISHED, START, end, deadline), end))
                .isEqualTo(ActivityStatus.FINISHED);
        assertThat(ActivityStatusMachine.autoTarget(
                scheduled(ActivityStatus.CANCELLED, START, end, deadline), end))
                .isEqualTo(ActivityStatus.CANCELLED);
    }

    private static TeamActivity scheduled(ActivityStatus status, LocalDateTime startAt,
                                          LocalDateTime endAt, LocalDateTime deadline) {
        TeamActivity activity = activity(status, deadline, 50);
        activity.setStartAt(startAt);
        activity.setEndAt(endAt);
        return activity;
    }

    private static void assertStateConflict(ActivityStatus from, ActivityStatus to) {
        assertThatThrownBy(() -> ActivityStatusMachine.requireTransition(from, to))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).errorCode())
                .isEqualTo(ErrorCode.ACTIVITY_STATE_CONFLICT);
    }

    private static void assertViolation(String field, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(business.data().toString()).contains(field);
                });
    }

    private static TeamActivity activity(ActivityStatus status, LocalDateTime deadline, Integer capacity) {
        TeamActivity activity = new TeamActivity();
        activity.setStatus(status);
        activity.setSignupDeadline(deadline);
        activity.setCapacity(capacity);
        return activity;
    }
}
