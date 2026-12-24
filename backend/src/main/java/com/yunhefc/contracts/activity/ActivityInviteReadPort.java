package com.yunhefc.contracts.activity;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 活动邀请只读端口：创建活动邀请前校验活动归属，并读取落地页展示信息。
 */
public interface ActivityInviteReadPort {

    /**
     * 按球队读取未删除活动；不存在、不属于该球队或已删除返回空。
     */
    Optional<ActivityInviteSnapshot> findForInvite(Long teamId, Long activityId);

    /**
     * 落地页展示摘要：包含已伪删除的活动，供过期/撤销/删除后的失效票根使用；不存在的 ID 不返回键。
     */
    Map<Long, ActivityInviteSnapshot> findForDisplay(Long teamId, Collection<Long> activityIds);

    /**
     * 管理端列表展示摘要：仅未删除活动，已删除活动不返回键（列表显示「—」）。
     */
    Map<Long, ActivityInviteSnapshot> findActiveForDisplay(Long teamId, Collection<Long> activityIds);
}
