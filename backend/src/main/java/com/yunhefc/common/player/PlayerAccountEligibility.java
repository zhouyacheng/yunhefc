package com.yunhefc.common.player;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.security.UserAccountReadPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 「本队正式球员 + 账号 ACTIVE」资格判定；活动补录与比赛补录共用。
 * 自助报名的账号锁仍由调用方自行获取。
 */
@Component
@RequiredArgsConstructor
public class PlayerAccountEligibility {

    private static final int ACCOUNT_ACTIVE = 1;

    private final PlayerReadPort playerReadPort;
    private final UserAccountReadPort userAccountReadPort;

    public boolean isFormalPlayer(PlayerSnapshot player) {
        return player != null
                && player.type() != null
                && player.type() == PlayerType.PLAYER.code();
    }

    /** 只读判定；不锁定账号行。 */
    public boolean isActiveAccount(Long userId) {
        return userId != null
                && userAccountReadPort.find(userId)
                        .map(account -> account.status() != null && account.status() == ACCOUNT_ACTIVE)
                        .orElse(false);
    }

    /** 读取本队正式且账号 ACTIVE 的球员；不满足时按字段校验失败（40001）返回。 */
    public PlayerSnapshot requireFormalActivePlayer(Long teamId, Long playerId) {
        PlayerSnapshot player = playerReadPort.findByIds(teamId, List.of(playerId)).stream()
                .findFirst()
                .orElseThrow(() -> invalidPlayer("球员不存在"));
        if (!isFormalPlayer(player)) {
            throw invalidPlayer("仅正式球员可补录报名");
        }
        if (!isActiveAccount(player.userId())) {
            throw invalidPlayer("该球员账号不可用");
        }
        return player;
    }

    private BusinessException invalidPlayer(String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, message,
                Map.of("details", Map.of("playerId", message)));
    }
}
