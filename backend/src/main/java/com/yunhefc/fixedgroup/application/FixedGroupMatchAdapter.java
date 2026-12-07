package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.fixedgroup.FixedGroupMatchPort;
import com.yunhefc.contracts.fixedgroup.FixedGroupRef;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import com.yunhefc.fixedgroup.domain.MatchGroupingFixedGroup;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMapper;
import com.yunhefc.fixedgroup.infrastructure.MatchGroupingFixedGroupMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 比赛分组侧别固定组映射端口实现（P-191）：物理替换，不保留伪删除行。
 */
@Component
@RequiredArgsConstructor
public class FixedGroupMatchAdapter implements FixedGroupMatchPort {

    private final MatchGroupingFixedGroupMapper mappingMapper;
    private final FixedGroupMapper groupMapper;

    @Override
    public Map<Integer, List<FixedGroupRef>> findSides(Long teamId, Long groupingId) {
        List<MatchGroupingFixedGroup> rows =
                mappingMapper.selectByGroupingId(teamId, groupingId);
        if (rows.isEmpty()) {
            return Map.of();
        }
        Map<Long, FixedGroup> groups = groupMapper.selectRowsByIds(teamId,
                        rows.stream().map(MatchGroupingFixedGroup::getFixedGroupId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(FixedGroup::getId, group -> group));
        Map<Integer, List<FixedGroupRef>> sides = new LinkedHashMap<>();
        for (MatchGroupingFixedGroup row : rows) {
            FixedGroup group = groups.get(row.getFixedGroupId());
            if (group == null) {
                continue;
            }
            sides.computeIfAbsent(row.getSide(), side -> new ArrayList<>())
                    .add(new FixedGroupRef(group.getId(), group.getGroupNo(), group.getName()));
        }
        sides.replaceAll((side, refs) -> refs.stream()
                .sorted((left, right) -> Integer.compare(left.groupNo(), right.groupNo()))
                .toList());
        return Map.copyOf(sides);
    }

    @Override
    public void replaceSides(Long teamId, Long groupingId, Map<Integer, List<Long>> groupIdsBySide) {
        mappingMapper.deleteByGroupingId(groupingId);
        List<MatchGroupingFixedGroup> rows = new ArrayList<>();
        groupIdsBySide.forEach((side, groupIds) -> {
            if (groupIds == null) {
                return;
            }
            for (Long groupId : groupIds.stream().distinct().toList()) {
                MatchGroupingFixedGroup row = new MatchGroupingFixedGroup();
                row.setTeamId(teamId);
                row.setGroupingId(groupingId);
                row.setSide(side);
                row.setFixedGroupId(groupId);
                row.setIsDeleted(0);
                rows.add(row);
            }
        });
        if (!rows.isEmpty()) {
            mappingMapper.insertBatch(rows);
        }
    }

    @Override
    public void deleteSides(Long groupingId) {
        mappingMapper.deleteByGroupingId(groupingId);
    }
}
