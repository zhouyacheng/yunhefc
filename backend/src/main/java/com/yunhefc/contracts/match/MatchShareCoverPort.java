package com.yunhefc.contracts.match;

import java.util.Optional;

/**
 * 分享封面只读端口：按球队读取比赛封面所需基本信息与已确认报名人数。
 */
public interface MatchShareCoverPort {

    Optional<MatchShareCoverSnapshot> findForCover(Long teamId, Long matchId);
}
