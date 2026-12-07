package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.fixedgroup.FixedGroupCycleMember;
import com.yunhefc.contracts.fixedgroup.FixedGroupCycleSnapshot;
import com.yunhefc.contracts.fixedgroup.FixedGroupDefinition;
import com.yunhefc.contracts.fixedgroup.FixedGroupReadPort;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupCycleMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMemberMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 季度固定小组只读端口实现（P-191）：向 M08 暴露已公示周期、组内成员与机动池。
 */
@Component
@RequiredArgsConstructor
public class FixedGroupReadAdapter implements FixedGroupReadPort {

    private final FixedGroupCycleMapper cycleMapper;
    private final FixedGroupMapper groupMapper;
    private final FixedGroupMemberMapper memberMapper;
    private final PlayerReadPort playerReadPort;

    @Override
    public Optional<FixedGroupCycleSnapshot> findPublishedCycle(Long teamId, LocalDate matchDate) {
        return Optional.ofNullable(cycleMapper.selectPublishedByQuarter(teamId,
                        FixedGroupWindow.quarterOf(matchDate)))
                .map(this::snapshot);
    }

    @Override
    public Optional<FixedGroupCycleSnapshot> findCycleByGroupIds(Long teamId,
                                                                 Collection<Long> groupIds) {
        if (groupIds == null || groupIds.isEmpty()) {
            return Optional.empty();
        }
        List<FixedGroup> groups = groupMapper.selectRowsByIds(teamId, groupIds);
        if (groups.size() != groupIds.stream().distinct().count()) {
            return Optional.empty();
        }
        FixedGroupCycle cycle = cycleMapper.selectByIdAndTeam(
                groups.get(0).getCycleId(), teamId);
        if (cycle == null) {
            return Optional.empty();
        }
        return Optional.of(snapshot(cycle));
    }

    private FixedGroupCycleSnapshot snapshot(FixedGroupCycle cycle) {
        List<FixedGroup> groups = groupMapper.selectByCycleId(cycle.getId());
        List<FixedGroupMember> members = memberMapper.selectByCycleId(cycle.getId());
        Map<Long, List<FixedGroupMember>> byGroup = members.stream()
                .filter(member -> member.getGroupId() != null)
                .collect(Collectors.groupingBy(FixedGroupMember::getGroupId));
        List<FixedGroupDefinition> definitions = groups.stream()
                .sorted(Comparator.comparingInt(FixedGroup::getGroupNo))
                .map(group -> new FixedGroupDefinition(
                        group.getId(), group.getGroupNo(), group.getName(),
                        byGroup.getOrDefault(group.getId(), List.of()).stream()
                                .sorted(Comparator.comparingInt(FixedGroupMember::getRankNo))
                                .map(FixedGroupReadAdapter::toMember)
                                .toList()))
                .toList();
        List<FixedGroupCycleMember> pool = new ArrayList<>(members.stream()
                .filter(member -> member.getGroupId() == null)
                .sorted(Comparator.comparingInt(FixedGroupMember::getRankNo))
                .map(FixedGroupReadAdapter::toMember)
                .toList());
        // 已公示周期补入季度内新入队球员；草稿保持生成快照。
        FixedGroupPoolAugmenter.resolvePoolMembers(cycle, members, playerReadPort)
                .forEach(member -> pool.add(toMember(member)));
        return new FixedGroupCycleSnapshot(cycle.getId(), cycle.getQuarter(),
                cycle.getStatus().code(), definitions, List.copyOf(pool));
    }

    private static FixedGroupCycleMember toMember(FixedGroupMember member) {
        return new FixedGroupCycleMember(
                member.getPlayerId(),
                member.getRankNo() == null ? Integer.MAX_VALUE : member.getRankNo(),
                member.getPosition() == null ? -1 : member.getPosition().code(),
                Position.codeOrNull(member.getSecondaryPosition()),
                Position.codeOrNull(member.getThirdPosition()));
    }
}
