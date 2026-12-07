package com.yunhefc.contracts.fixedgroup;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;

/**
 * 季度固定小组只读端口；供 M08 分组在生成「按固定小组」策略时读取已公示周期与补位候选。
 *
 * <p>策略 0/1 不读取本端口，行为不变。
 */
public interface FixedGroupReadPort {

    /**
     * 比赛开赛日所在自然季度的已公示周期；没有则返回空。
     *
     * <p>返回快照的机动池会动态补入季度内新入队的正式 ACTIVE 球员（建档日期不晚于季度末）；
     * 草稿不补入。
     */
    Optional<FixedGroupCycleSnapshot> findPublishedCycle(Long teamId, LocalDate matchDate);

    /**
     * 包含全部给定固定组的周期；用于按已落库的侧别映射回读组名、成员与机动池。
     * 任一固定组不属于该球队或不存在时返回空。
     */
    Optional<FixedGroupCycleSnapshot> findCycleByGroupIds(Long teamId, Collection<Long> groupIds);
}
