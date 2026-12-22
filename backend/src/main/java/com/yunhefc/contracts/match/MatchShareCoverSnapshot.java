package com.yunhefc.contracts.match;

import java.time.LocalDateTime;

/**
 * 跨模块读取的比赛分享封面数据快照。
 */
public record MatchShareCoverSnapshot(
        Long id,
        String title,
        LocalDateTime startAt,
        LocalDateTime endAt,
        String venue,
        LocalDateTime signupDeadline,
        int confirmedCount,
        Integer capacity,
        Integer status) {

    /** 报名中：封面提示语引导报名或候补。 */
    public boolean signupOpen() {
        return status != null && status == MatchStatusCodes.SIGNUP_OPEN;
    }

    /** 进行中或已结束：封面提示语引导查看赛果。 */
    public boolean inProgressOrFinished() {
        return status != null && (status == MatchStatusCodes.IN_PROGRESS
                || status == MatchStatusCodes.FINISHED);
    }
}
