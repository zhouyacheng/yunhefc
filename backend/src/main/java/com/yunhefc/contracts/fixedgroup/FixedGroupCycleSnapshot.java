package com.yunhefc.contracts.fixedgroup;

import java.util.List;

/**
 * 季度周期只读快照：固定组（含成员）与机动池。
 *
 * <p>{@code pool} 为未归入任何固定组的成员；已公示周期还会动态补入季度内新入队的
 * 正式 ACTIVE 球员（排名接在现有成员之后），比赛分组据此按位置补位。草稿不补入。
 */
public record FixedGroupCycleSnapshot(
        Long id,
        String quarter,
        int status,
        List<FixedGroupDefinition> groups,
        List<FixedGroupCycleMember> pool) {
}
