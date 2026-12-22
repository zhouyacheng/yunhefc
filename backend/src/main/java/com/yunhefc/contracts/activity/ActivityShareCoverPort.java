package com.yunhefc.contracts.activity;

import java.util.Optional;

/**
 * 分享封面只读端口：按球队读取活动封面所需基本信息与有效报名人数。
 */
public interface ActivityShareCoverPort {

    Optional<ActivityShareCoverSnapshot> findForCover(Long teamId, Long activityId);
}
