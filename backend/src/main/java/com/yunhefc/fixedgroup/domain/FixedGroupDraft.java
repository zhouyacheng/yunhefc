package com.yunhefc.fixedgroup.domain;

import java.util.List;

/**
 * 分组生成结果：固定组按组号连续编号，其余排名球员进入机动池。
 */
public record FixedGroupDraft(
        int groupCount,
        List<FixedGroupDraftGroup> groups,
        List<Long> pool) {

    public record FixedGroupDraftGroup(int groupNo, List<Long> playerIds) {
    }
}
