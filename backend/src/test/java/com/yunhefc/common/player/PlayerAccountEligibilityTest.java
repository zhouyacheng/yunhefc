package com.yunhefc.common.player;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.contracts.security.UserAccountSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

class PlayerAccountEligibilityTest {

    private static final long TEAM_ID = 1L;
    private static final long PLAYER_ID = 2L;
    private static final long USER_ID = 3L;

    private final PlayerReadPort playerReadPort = mock(PlayerReadPort.class);
    private final UserAccountReadPort userAccountReadPort = mock(UserAccountReadPort.class);
    private final PlayerAccountEligibility eligibility =
            new PlayerAccountEligibility(playerReadPort, userAccountReadPort);

    @Test
    void returnsFormalPlayerWithActiveAccount() {
        when(playerReadPort.findByIds(TEAM_ID, List.of(PLAYER_ID)))
                .thenReturn(List.of(player(1)));
        when(userAccountReadPort.find(USER_ID)).thenReturn(Optional.of(account(1)));

        assertThat(eligibility.requireFormalActivePlayer(TEAM_ID, PLAYER_ID).id())
                .isEqualTo(PLAYER_ID);
    }

    @Test
    void rejectsMissingGuestAndDisabledAccount() {
        when(playerReadPort.findByIds(TEAM_ID, List.of(PLAYER_ID))).thenReturn(List.of());
        assertValidation(() -> eligibility.requireFormalActivePlayer(TEAM_ID, PLAYER_ID));

        when(playerReadPort.findByIds(TEAM_ID, List.of(PLAYER_ID)))
                .thenReturn(List.of(player(0)));
        assertValidation(() -> eligibility.requireFormalActivePlayer(TEAM_ID, PLAYER_ID));

        when(playerReadPort.findByIds(TEAM_ID, List.of(PLAYER_ID)))
                .thenReturn(List.of(player(1)));
        when(userAccountReadPort.find(USER_ID)).thenReturn(Optional.of(account(0)));
        assertValidation(() -> eligibility.requireFormalActivePlayer(TEAM_ID, PLAYER_ID));
    }

    @Test
    void nullPlayerOrAccountIsNotEligible() {
        assertThat(eligibility.isFormalPlayer(null)).isFalse();
        assertThat(eligibility.isActiveAccount(null)).isFalse();
    }

    private static void assertValidation(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).errorCode())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    private static PlayerSnapshot player(int type) {
        return PlayerSnapshot.withoutPositionsAndRemark(
                PLAYER_ID, TEAM_ID, USER_ID, "测试球员", 8, type, 1,
                new BigDecimal("3.00"), null);
    }

    private static UserAccountSnapshot account(int status) {
        return new UserAccountSnapshot(USER_ID, "138****0000", status, "ACTIVE", false,
                Set.of("PLAYER"), null, false);
    }
}
