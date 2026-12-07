package com.yunhefc.contracts.fixedgroup;

import java.util.List;

/**
 * 季度周期只读快照：固定组（含成员）与机动池。
 *
 * <p>{@code pool} 为未归入任何固定组的成员；比赛分组据此按位置补位。
 */
public record FixedGroupCycleSnapshot(
        Long id,
        String quarter,
        int status,
        List<FixedGroupDefinition> groups,
        List<FixedGroupCycleMember> pool) {
}
