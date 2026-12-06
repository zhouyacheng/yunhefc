package com.yunhefc.player.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.contracts.player.Position;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlayerPositionsTest {

    private static final PlayerPositions.OptionalPosition ABSENT = PlayerPositions.OptionalPosition.absent();

    @Test
    void keepsCurrentPositionsWhenNothingProvided() {
        PlayerPositions.Resolved resolved = PlayerPositions.resolve(
                Position.MIDFIELDER, ABSENT, ABSENT, Position.DEFENDER, Position.FORWARD);

        assertThat(resolved.secondary()).isEqualTo(Position.DEFENDER);
        assertThat(resolved.third()).isEqualTo(Position.FORWARD);
    }

    @Test
    void clearsSecondaryAndThirdTogether() {
        PlayerPositions.Resolved resolved = PlayerPositions.resolve(
                Position.MIDFIELDER,
                PlayerPositions.OptionalPosition.of(null),
                ABSENT,
                Position.DEFENDER,
                Position.FORWARD);

        assertThat(resolved.secondary()).isNull();
        assertThat(resolved.third()).isNull();
    }

    @Test
    void clearsThirdOnly() {
        PlayerPositions.Resolved resolved = PlayerPositions.resolve(
                Position.MIDFIELDER,
                ABSENT,
                PlayerPositions.OptionalPosition.of(null),
                Position.DEFENDER,
                Position.FORWARD);

        assertThat(resolved.secondary()).isEqualTo(Position.DEFENDER);
        assertThat(resolved.third()).isNull();
    }

    @Test
    void rejectsThirdWithoutSecondary() {
        assertThatThrownBy(() -> PlayerPositions.resolve(
                Position.MIDFIELDER,
                ABSENT,
                PlayerPositions.OptionalPosition.of(Position.FORWARD),
                null,
                null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("设置第三位置前请先设置第二位置");

        assertThatThrownBy(() -> PlayerPositions.resolve(
                Position.MIDFIELDER,
                PlayerPositions.OptionalPosition.of(null),
                PlayerPositions.OptionalPosition.of(Position.FORWARD),
                Position.DEFENDER,
                null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("设置第三位置前请先设置第二位置");
    }

    @Test
    void rejectsPositionsEqualToPrimary() {
        assertThatThrownBy(() -> PlayerPositions.resolve(
                Position.MIDFIELDER,
                PlayerPositions.OptionalPosition.of(Position.MIDFIELDER),
                ABSENT,
                null,
                null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("第二位置不能与第一位置相同");
        assertThatThrownBy(() -> PlayerPositions.resolve(
                Position.MIDFIELDER,
                PlayerPositions.OptionalPosition.of(Position.DEFENDER),
                PlayerPositions.OptionalPosition.of(Position.MIDFIELDER),
                null,
                null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("第三位置不能与第一位置相同");
    }

    @Test
    void rejectsDuplicateThird() {
        assertThatThrownBy(() -> PlayerPositions.resolve(
                Position.MIDFIELDER,
                PlayerPositions.OptionalPosition.of(Position.DEFENDER),
                PlayerPositions.OptionalPosition.of(Position.DEFENDER),
                null,
                null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("第三位置不能与第二位置相同");
    }

    @Test
    void clearsCollidingPositionsWhenPrimaryChanges() {
        PlayerPositions.Resolved resolved = PlayerPositions.resolve(
                Position.DEFENDER, ABSENT, ABSENT, Position.DEFENDER, Position.FORWARD);

        assertThat(resolved.secondary()).isNull();
        assertThat(resolved.third()).isNull();
    }

    @Test
    void clearsThirdWhenItCollidesWithNewPrimary() {
        PlayerPositions.Resolved resolved = PlayerPositions.resolve(
                Position.FORWARD, ABSENT, ABSENT, Position.DEFENDER, Position.FORWARD);

        assertThat(resolved.secondary()).isEqualTo(Position.DEFENDER);
        assertThat(resolved.third()).isNull();
    }

    @Test
    void rejectsExplicitSecondaryCollidingWithExistingThird() {
        assertThatThrownBy(() -> PlayerPositions.resolve(
                Position.FORWARD,
                PlayerPositions.OptionalPosition.of(Position.MIDFIELDER),
                ABSENT,
                Position.DEFENDER,
                Position.MIDFIELDER))
                .isInstanceOf(BusinessException.class)
                .hasMessage("第三位置不能与第二位置相同");
    }

    @Test
    void acceptsProvidedTriple() {
        PlayerPositions.Resolved resolved = PlayerPositions.resolve(
                Position.MIDFIELDER,
                PlayerPositions.OptionalPosition.of(Position.DEFENDER),
                PlayerPositions.OptionalPosition.of(Position.FORWARD),
                null,
                null);

        assertThat(resolved.secondary()).isEqualTo(Position.DEFENDER);
        assertThat(resolved.third()).isEqualTo(Position.FORWARD);
    }
}
