package com.yunhefc.fixedgroup.application;

import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;

import java.util.List;

/**
 * 周期详情读模型：周期行、固定组（含成员）与机动池；warnings 为生成时快照的实时告警。
 *
 * <p><b>仅供应用层内部使用，不直接序列化。</b>FGR-03 控制器必须映射为响应 DTO
 * （java-rules §5「不把实体直接序列化给前端」），避免把 {@code isDeleted} 等持久化字段暴露到 wire。
 */
public record FixedGroupCycleDetail(
        FixedGroupCycle cycle,
        List<FixedGroupGroupView> groups,
        List<FixedGroupMember> pool,
        List<String> warnings) {

    public record FixedGroupGroupView(Long id, int groupNo, String name, List<FixedGroupMember> members) {
    }
}
