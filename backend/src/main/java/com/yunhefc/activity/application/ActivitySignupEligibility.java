package com.yunhefc.activity.application;

import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.security.UserAccountReadPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 活动报名资格判定：正式球员 + 账号 ACTIVE，自助报名与管理端补录共用。
 * 错误码由调用方映射；自助报名的账号锁仍由调用方自行获取。
 */
@Component
@RequiredArgsConstructor
class ActivitySignupEligibility {

    private static final int ACCOUNT_ACTIVE = 1;

    private final UserAccountReadPort userAccountReadPort;

    boolean isFormalPlayer(PlayerSnapshot player) {
        return player != null
                && player.type() != null
                && player.type() == PlayerType.PLAYER.code();
    }

    /** 只读判定；不锁定账号行。 */
    boolean isActiveAccount(Long userId) {
        return userId != null
                && userAccountReadPort.find(userId)
                        .map(account -> account.status() != null && account.status() == ACCOUNT_ACTIVE)
                        .orElse(false);
    }
}
