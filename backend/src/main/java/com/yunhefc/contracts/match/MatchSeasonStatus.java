package com.yunhefc.contracts.match;

import java.time.LocalDateTime;

/**
 * 比赛赛季与终态口径；供比赛快照与摘要快照共用，避免两套实现。
 */
public interface MatchSeasonStatus {

    Integer status();

    String season();

    LocalDateTime startAt();

    /**
     * 已结束：status=4。
     */
    default boolean finished() {
        return status() != null && status() == MatchStatusCodes.FINISHED;
    }

    /**
     * 有效赛季：season 字段，为空时取开赛时间在 Asia/Shanghai 的年份。
     */
    default String effectiveSeason() {
        String value = season();
        if (value != null && !value.isBlank()) {
            return value;
        }
        LocalDateTime start = startAt();
        return start == null ? null : String.valueOf(start.getYear());
    }

    /**
     * 是否为指定赛季的已结束比赛。
     */
    default boolean finishedInSeason(String season) {
        return finished() && season != null && season.equals(effectiveSeason());
    }
}
