package com.yunhefc.fixedgroup.application;

import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;

import java.util.List;

/**
 * 周期详情读模型：周期行、固定组（含成员）与机动池；warnings 为生成时快照的实时告警。
 *
 * <p>对外 DTO 由接口票（FGR-03）映射，本模型只服务应用层与后续控制器。
 */
public record FixedGroupCycleDetail(
        FixedGroupCycle cycle,
        List<FixedGroupGroupView> groups,
        List<FixedGroupMember> pool,
        List<String> warnings) {

    public record FixedGroupGroupView(Long id, int groupNo, String name, List<FixedGroupMember> members) {
    }
}
