package com.yunhefc.vote.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

class VoteDomainTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 29, 12, 0);

    @Test
    void statusCodesAndLabels() {
        assertThat(VoteStatus.of(0)).isEqualTo(VoteStatus.ONGOING);
        assertThat(VoteStatus.of(1)).isEqualTo(VoteStatus.CLOSED);
        assertThat(VoteStatus.of(2)).isEqualTo(VoteStatus.CANCELLED);
        assertThatThrownBy(() -> VoteStatus.of(3)).isInstanceOf(IllegalArgumentException.class);
        assertThat(VoteStatus.CLOSED.label()).isEqualTo("CLOSED");
    }

    @Test
    void titleTrimmedAndBounded() {
        assertThat(VoteRules.requireTitle("  球衣配色  ")).isEqualTo("球衣配色");
        assertThat(VoteRules.requireTitle("名".repeat(64))).isEqualTo("名".repeat(64));
        assertThatThrownBy(() -> VoteRules.requireTitle("   "))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThatThrownBy(() -> VoteRules.requireTitle("名".repeat(65)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void descriptionEmptyStoredAsBlankString() {
        assertThat(VoteRules.normalizeDescription(null)).isEmpty();
        assertThat(VoteRules.normalizeDescription("   ")).isEmpty();
        assertThat(VoteRules.normalizeDescription("  说明  ")).isEqualTo("说明");
        assertThatThrownBy(() -> VoteRules.normalizeDescription("字".repeat(501)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void optionsMustBeTwoToTen() {
        assertThatCode(() -> VoteRules.requireOptionCount(2)).doesNotThrowAnyException();
        assertThatCode(() -> VoteRules.requireOptionCount(10)).doesNotThrowAnyException();
        for (int count : new int[]{0, 1, 11}) {
            assertThatThrownBy(() -> VoteRules.requireOptionCount(count))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }
    }

    @Test
    void optionLabelTrimmedAndBounded() {
        assertThat(VoteRules.requireOptionLabel(" 深 ")).isEqualTo("深");
        assertThat(VoteRules.requireOptionLabel("字".repeat(64))).hasSize(64);
        assertThatThrownBy(() -> VoteRules.requireOptionLabel(" ")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireOptionLabel("字".repeat(65)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void maxChoicesWithinOptionCount() {
        assertThat(VoteRules.requireMaxChoices(1, 3)).isEqualTo(1);
        assertThat(VoteRules.requireMaxChoices(3, 3)).isEqualTo(3);
        for (Integer value : new Integer[]{null, 0, 4}) {
            assertThatThrownBy(() -> VoteRules.requireMaxChoices(value, 3))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        }
    }

    @Test
    void deadlineMustBeFuture() {
        assertThatCode(() -> VoteRules.requireDeadlineFuture(NOW.plusSeconds(1), NOW))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> VoteRules.requireDeadlineFuture(NOW, NOW))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireDeadlineFuture(NOW.minusSeconds(1), NOW))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireDeadlineFuture(null, NOW))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void closedDerivedFromStatusAndDeadline() {
        assertThat(VoteRules.isClosed(vote(VoteStatus.ONGOING, NOW.plusDays(1)), NOW)).isFalse();
        // 读侧兜底：定时任务尚未落库时已过 deadline 即视为终态。
        assertThat(VoteRules.isClosed(vote(VoteStatus.ONGOING, NOW), NOW)).isTrue();
        assertThat(VoteRules.isClosed(vote(VoteStatus.ONGOING, NOW.minusSeconds(1)), NOW)).isTrue();
        assertThat(VoteRules.isClosed(vote(VoteStatus.CLOSED, NOW.plusDays(1)), NOW)).isTrue();
        assertThat(VoteRules.isClosed(vote(VoteStatus.CANCELLED, NOW.plusDays(1)), NOW)).isTrue();
    }

    @Test
    void terminalWritesRejectedWith40921() {
        assertThatCode(() -> VoteRules.requireOpen(vote(VoteStatus.ONGOING, NOW.plusDays(1)), NOW))
                .doesNotThrowAnyException();
        for (Vote vote : List.of(
                vote(VoteStatus.ONGOING, NOW),
                vote(VoteStatus.CLOSED, NOW.plusDays(1)),
                vote(VoteStatus.CANCELLED, NOW.plusDays(1)))) {
            assertThatThrownBy(() -> VoteRules.requireOpen(vote, NOW))
                    .isInstanceOfSatisfying(BusinessException.class,
                            ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.VOTE_ALREADY_CLOSED));
        }
    }

    @Test
    void ballotIdsDedupedBoundedAndOwned() {
        Set<Long> owned = Set.of(11L, 12L, 13L);
        assertThat(VoteRules.requireBallotOptionIds(List.of(12L, 11L), 3, owned))
                .containsExactlyInAnyOrder(11L, 12L);

        assertThatThrownBy(() -> VoteRules.requireBallotOptionIds(List.of(), 3, owned))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireBallotOptionIds(null, 3, owned))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireBallotOptionIds(List.of(11L, 12L, 13L), 2, owned))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireBallotOptionIds(List.of(11L, 11L), 3, owned))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireBallotOptionIds(List.of(11L, 99L), 3, owned))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireBallotOptionIds(
                java.util.Arrays.asList(11L, (Long) null), 3, owned))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void imageObjectKeyMustMatchVotePrefixAndOwner() {
        String valid = "vote/7/01SZ3M8TQGVWYH4KNPA6REBD9F.jpg";
        assertThatCode(() -> VoteRules.requireImageObjectKey(valid, 7L)).doesNotThrowAnyException();
        assertThatCode(() -> VoteRules.requireImageObjectKey(
                "vote/7/01SZ3M8TQGVWYH4KNPA6REBD9F.png", 7L)).doesNotThrowAnyException();
        assertThatCode(() -> VoteRules.requireImageObjectKey(
                "vote/7/01SZ3M8TQGVWYH4KNPA6REBD9F.webp", 7L)).doesNotThrowAnyException();

        // 他人对象键、非法前缀、非法扩展名、非法 ULID、空值。
        assertThatThrownBy(() -> VoteRules.requireImageObjectKey(valid, 8L))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireImageObjectKey("content/7/x.jpg", 7L))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireImageObjectKey("vote/7/x.GIF", 7L))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireImageObjectKey("vote/7/not-ulid-here.jpg", 7L))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireImageObjectKey(null, 7L))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void scopeAndStatusFilterCodes() {
        assertThatCode(() -> VoteRules.requireScope(0)).doesNotThrowAnyException();
        assertThatCode(() -> VoteRules.requireScope(2)).doesNotThrowAnyException();
        assertThatThrownBy(() -> VoteRules.requireScope(null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> VoteRules.requireScope(3)).isInstanceOf(BusinessException.class);

        assertThatCode(() -> VoteRules.requireStatusFilter(null)).doesNotThrowAnyException();
        assertThatCode(() -> VoteRules.requireStatusFilter(2)).doesNotThrowAnyException();
        assertThatThrownBy(() -> VoteRules.requireStatusFilter(5)).isInstanceOf(BusinessException.class);
    }

    private Vote vote(VoteStatus status, LocalDateTime deadlineAt) {
        Vote vote = new Vote();
        vote.setStatus(status);
        vote.setDeadlineAt(deadlineAt);
        return vote;
    }
}
