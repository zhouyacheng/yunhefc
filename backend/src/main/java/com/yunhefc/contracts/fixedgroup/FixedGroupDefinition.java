package com.yunhefc.contracts.fixedgroup;

import java.util.List;

/**
 * 固定组只读快照：组号 1–8 与组内成员；组名由组号派生。
 */
public record FixedGroupDefinition(
        Long id,
        int groupNo,
        String name,
        List<FixedGroupCycleMember> members) {
}
