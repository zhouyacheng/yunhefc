package com.yunhefc.fixedgroup.domain;

import com.yunhefc.contracts.player.Position;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 固定小组均衡提示；永不阻断（GROUP-18/19、02 §6.18）。
 *
 * <p>只告警三件事：组内人数不是 4、每组缺少后卫/中场/前锋、固定组成员三级位置未齐。
 * 门将不要求每组一个，本域不产生门将告警——比赛选两组时由 B06 按两队合计校验。
 */
public final class FixedGroupWarnings {

    private static final int DEFENDER = Position.DEFENDER.code();
    private static final int MIDFIELDER = Position.MIDFIELDER.code();
    private static final int FORWARD = Position.FORWARD.code();

    private FixedGroupWarnings() {
    }

    public static List<String> compute(int groupCount,
                                       List<FixedGroupMembership> fixedMembers,
                                       Map<Long, FixedGroupPlayerStat> stats,
                                       Map<Long, String> names) {
        List<String> warnings = new ArrayList<>();
        Map<Integer, List<FixedGroupMembership>> byGroup = fixedMembers.stream()
                .collect(Collectors.groupingBy(FixedGroupMembership::groupNo,
                        TreeMap::new, Collectors.toList()));

        for (int groupNo = 1; groupNo <= groupCount; groupNo++) {
            List<FixedGroupMembership> members = byGroup.getOrDefault(groupNo, List.of());
            String groupName = FixedGroupNames.name(groupNo);
            if (members.size() != FixedGroupRules.GROUP_SIZE) {
                warnings.add(groupName + "人数为 " + members.size() + " 人（应为 4 人）");
            }
            Set<Integer> positions = members.stream()
                    .map(member -> stats.get(member.playerId()))
                    .filter(Objects::nonNull)
                    .map(FixedGroupPlayerStat::position)
                    .collect(Collectors.toSet());
            List<String> missing = new ArrayList<>();
            if (!positions.contains(DEFENDER)) {
                missing.add("后卫");
            }
            if (!positions.contains(MIDFIELDER)) {
                missing.add("中场");
            }
            if (!positions.contains(FORWARD)) {
                missing.add("前锋");
            }
            if (!missing.isEmpty()) {
                warnings.add(groupName + "缺少" + String.join("、", missing));
            }
        }

        List<Long> missingPositions = missingPositionPlayerIds(fixedMembers, stats);
        if (!missingPositions.isEmpty()) {
            String joined = missingPositions.stream()
                    .map(id -> names.getOrDefault(id, "球员#" + id))
                    .collect(Collectors.joining("、"));
            warnings.add("三级位置未齐：" + joined);
        }
        return List.copyOf(warnings);
    }

    /**
     * 固定组成员中三级位置未齐（缺失或重复）的球员 ID；公示前置与告警共用同一口径。
     */
    public static List<Long> missingPositionPlayerIds(List<FixedGroupMembership> fixedMembers,
                                                      Map<Long, FixedGroupPlayerStat> stats) {
        return fixedMembers.stream()
                .filter(member -> {
                    FixedGroupPlayerStat stat = stats.get(member.playerId());
                    return stat == null || !FixedGroupRules.hasCompleteThreePositions(stat);
                })
                .map(FixedGroupMembership::playerId)
                .distinct()
                .sorted()
                .toList();
    }
}
