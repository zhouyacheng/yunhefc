package com.yunhefc.player.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;

/** 球员写路径的唯一键冲突翻译；避免各调用方各写一份 catch。 */
final class PlayerWriteConflict {

    private static final Logger log = LoggerFactory.getLogger(PlayerWriteConflict.class);

    private PlayerWriteConflict() {
    }

    static BusinessException translate(DuplicateKeyException ex, Long teamId, Long playerRef) {
        String cause = ex.getMostSpecificCause().getMessage();
        if (cause != null && cause.contains("uk_player_team_formal_jersey")) {
            log.warn("正式球员号码唯一键冲突, teamId={}, playerRef={}", teamId, playerRef);
            return new BusinessException(ErrorCode.DUPLICATE_JERSEY);
        }
        log.warn("球员档案唯一键冲突, teamId={}, playerRef={}", teamId, playerRef);
        return new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "球员档案已存在");
    }
}
