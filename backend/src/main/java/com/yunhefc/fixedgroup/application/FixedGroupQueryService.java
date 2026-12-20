package com.yunhefc.fixedgroup.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.common.api.PageQuery;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.contracts.grouping.GroupingReadPort;
import com.yunhefc.contracts.match.MatchSummaryReadPort;
import com.yunhefc.contracts.match.MatchSummarySnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupCycleStatus;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import com.yunhefc.fixedgroup.domain.MatchGroupingFixedGroup;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupCycleDetailView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupCycleSummaryView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupMemberView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupPairingView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupPairingsView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupPublicView;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupStatsWindow;
import com.yunhefc.fixedgroup.dto.FixedGroupDtos.FixedGroupView;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupCycleMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMemberMapper;
import com.yunhefc.fixedgroup.infrastructure.MatchGroupingFixedGroupMapper;
import com.yunhefc.infra.storage.ImageUrlSigner;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 季度固定小组读侧（FGR-01/02/03/08）：周期、固定组、机动池与组对历史。
 *
 * <p>成员姓名、号码与头像来自当前球员档案；四项统计取生成时快照，不随资料变化。
 */
@Service
@RequiredArgsConstructor
public class FixedGroupQueryService {

    private final FixedGroupApplicationService applicationService;
    private final FixedGroupCycleMapper cycleMapper;
    private final FixedGroupMapper groupMapper;
    private final FixedGroupMemberMapper memberMapper;
    private final MatchGroupingFixedGroupMapper matchGroupingFixedGroupMapper;
    private final PlayerReadPort playerReadPort;
    private final ImageUrlSigner imageUrlSigner;
    private final MatchSummaryReadPort matchSummaryReadPort;
    private final GroupingReadPort groupingReadPort;

    /** FGR-01：最新已公示周期；无已公示返回空结构，草稿不可见。 */
    @Transactional(readOnly = true)
    public FixedGroupPublicView current() {
        AuthPrincipal principal = CurrentUser.principal();
        FixedGroupCycle cycle = cycleMapper.selectLatestPublished(principal.teamId());
        if (cycle == null) {
            return new FixedGroupPublicView(null, null, null, List.of(), List.of());
        }
        List<FixedGroup> groups = groupMapper.selectByCycleId(cycle.getId());
        List<FixedGroupMember> members = memberMapper.selectByCycleId(cycle.getId());
        List<FixedGroupMember> extra =
                FixedGroupPoolAugmenter.resolvePoolMembers(cycle, members, playerReadPort);
        List<FixedGroupMember> allMembers = new ArrayList<>(members);
        allMembers.addAll(extra);
        Map<Long, PlayerSnapshot> players = loadPlayers(cycle.getTeamId(), allMembers);
        List<FixedGroupMember> pool = mergePool(members.stream()
                .filter(member -> member.getGroupId() == null)
                .toList(), extra);
        return new FixedGroupPublicView(
                cycle.getQuarter(),
                cycle.getPublishedAt(),
                new FixedGroupStatsWindow(cycle.getStatsWindowStart(), cycle.getStatsWindowEnd()),
                groupViews(groups, members, players),
                memberViews(pool, players));
    }

    /** FGR-02：周期列表，草稿与历史均返回。 */
    @Transactional(readOnly = true)
    public PageResponse<FixedGroupCycleSummaryView> cycles(Integer status, String quarter,
                                                           long page, long pageSize) {
        PageQuery pageQuery = PageQuery.of(page, pageSize);
        FixedGroupCycleStatus statusFilter = parseStatus(status);
        AuthPrincipal principal = CurrentUser.principal();
        Page<FixedGroupCycle> result = cycleMapper.selectPage(
                new Page<>(pageQuery.page(), pageQuery.pageSize()),
                new LambdaQueryWrapper<FixedGroupCycle>()
                        .eq(FixedGroupCycle::getTeamId, principal.teamId())
                        .eq(statusFilter != null, FixedGroupCycle::getStatus, statusFilter)
                        .eq(quarter != null && !quarter.isBlank(),
                                FixedGroupCycle::getQuarter, quarter)
                        .orderByDesc(FixedGroupCycle::getQuarter)
                        .orderByDesc(FixedGroupCycle::getId));
        Map<Long, String> generatedByNames = playerReadPort.findNamesByUserIds(principal.teamId(),
                result.getRecords().stream().map(FixedGroupCycle::getGeneratedBy).toList());
        return PageResponse.of(result.getRecords().stream()
                        .map(cycle -> summaryView(cycle, generatedByNames.get(cycle.getGeneratedBy())))
                        .toList(),
                result.getTotal(), pageQuery.page(), pageQuery.pageSize());
    }

    /** FGR-03：周期详情；不存在或其他球队 404。 */
    @Transactional(readOnly = true)
    public FixedGroupCycleDetailView detail(Long cycleId) {
        return toDetailView(applicationService.detail(cycleId));
    }

    /** FGR-08：本季度已用组对，按比赛时间倒序。 */
    @Transactional(readOnly = true)
    public FixedGroupPairingsView pairings(Long cycleId) {
        AuthPrincipal principal = CurrentUser.principal();
        FixedGroupCycle cycle = applicationService.detail(cycleId).cycle();
        List<FixedGroup> groups = groupMapper.selectByCycleId(cycleId);
        if (groups.isEmpty()) {
            return new FixedGroupPairingsView(List.of());
        }
        Map<Long, Integer> groupNoById = groups.stream()
                .collect(Collectors.toMap(FixedGroup::getId, FixedGroup::getGroupNo));
        List<MatchGroupingFixedGroup> mappings =
                matchGroupingFixedGroupMapper.selectByFixedGroupIds(
                        principal.teamId(), groupNoById.keySet());
        if (mappings.isEmpty()) {
            return new FixedGroupPairingsView(List.of());
        }
        Map<Long, Long> matchIdByGrouping = groupingReadPort.findMatchIdsByGroupingIds(
                mappings.stream().map(MatchGroupingFixedGroup::getGroupingId).distinct().toList());
        Map<Long, List<MatchGroupingFixedGroup>> byMatch = mappings.stream()
                .filter(mapping -> matchIdByGrouping.containsKey(mapping.getGroupingId()))
                .collect(Collectors.groupingBy(
                        mapping -> matchIdByGrouping.get(mapping.getGroupingId())));

        LocalDateTime quarterStart = cycle.getStatsWindowStart().plusMonths(3).atStartOfDay();
        LocalDateTime quarterEnd = quarterStart.plusMonths(3);
        Map<Long, MatchSummarySnapshot> summaries = matchSummaryReadPort.findSummaries(
                byMatch.keySet(), principal.teamId());
        List<FixedGroupPairingView> items = new ArrayList<>();
        for (Map.Entry<Long, List<MatchGroupingFixedGroup>> entry : byMatch.entrySet()) {
            MatchSummarySnapshot match = summaries.get(entry.getKey());
            if (match == null || match.startAt() == null
                    || match.startAt().isBefore(quarterStart) || !match.startAt().isBefore(quarterEnd)) {
                continue;
            }
            items.add(new FixedGroupPairingView(
                    match.id(), match.title(), match.startAt(),
                    sideGroupNos(entry.getValue(), groupNoById, 0, principal.teamId()),
                    sideGroupNos(entry.getValue(), groupNoById, 1, principal.teamId())));
        }
        items.sort(Comparator.comparing(FixedGroupPairingView::startAt).reversed()
                .thenComparing(FixedGroupPairingView::matchId, Comparator.reverseOrder()));
        return new FixedGroupPairingsView(items);
    }

    /**
     * 内部详情映射为响应对象；供读接口与写接口复用，避免把实体直接序列化到 wire。
     */
    public FixedGroupCycleDetailView toDetailView(FixedGroupCycleDetail detail) {
        FixedGroupCycle cycle = detail.cycle();
        List<FixedGroupMember> persisted = new ArrayList<>();
        detail.groups().forEach(group -> persisted.addAll(group.members()));
        persisted.addAll(detail.pool());
        List<FixedGroupMember> extra =
                FixedGroupPoolAugmenter.resolvePoolMembers(cycle, persisted, playerReadPort);
        List<FixedGroupMember> allMembers = new ArrayList<>(persisted);
        allMembers.addAll(extra);
        Map<Long, PlayerSnapshot> players = loadPlayers(cycle.getTeamId(), allMembers);
        List<FixedGroupView> groups = detail.groups().stream()
                .map(group -> new FixedGroupView(group.id(), group.groupNo(), group.name(),
                        memberViews(group.members().stream()
                                .sorted(Comparator.comparing(FixedGroupMember::getPlayerId))
                                .toList(), players)))
                .toList();
        List<FixedGroupMember> pool = mergePool(detail.pool(), extra);
        return new FixedGroupCycleDetailView(
                cycle.getId(), cycle.getQuarter(),
                cycle.getStatus().code(), cycle.getStatus().label(),
                cycle.getPublishedAt(), cycle.getGeneratedAt(),
                new FixedGroupStatsWindow(cycle.getStatsWindowStart(), cycle.getStatsWindowEnd()),
                cycle.getSeed(), cycle.getRosterFingerprint(), detail.warnings(),
                groups, memberViews(pool, players));
    }

    private static List<FixedGroupMember> mergePool(List<FixedGroupMember> persisted,
                                                    List<FixedGroupMember> extra) {
        List<FixedGroupMember> pool = new ArrayList<>(persisted);
        pool.addAll(extra);
        pool.sort(Comparator.comparingInt(FixedGroupMember::getRankNo));
        return pool;
    }

    private List<FixedGroupView> groupViews(List<FixedGroup> groups,
                                            List<FixedGroupMember> members,
                                            Map<Long, PlayerSnapshot> players) {
        Map<Long, List<FixedGroupMember>> byGroup = members.stream()
                .filter(member -> member.getGroupId() != null)
                .collect(Collectors.groupingBy(FixedGroupMember::getGroupId));
        return groups.stream()
                .sorted(Comparator.comparingInt(FixedGroup::getGroupNo))
                .map(group -> new FixedGroupView(group.getId(), group.getGroupNo(), group.getName(),
                        memberViews(byGroup.getOrDefault(group.getId(), List.of()).stream()
                                .sorted(Comparator.comparing(FixedGroupMember::getPlayerId))
                                .toList(), players)))
                .toList();
    }

    private List<FixedGroupMemberView> memberViews(List<FixedGroupMember> members,
                                                   Map<Long, PlayerSnapshot> players) {
        return members.stream().map(member -> {
            PlayerSnapshot player = players.get(member.getPlayerId());
            return new FixedGroupMemberView(
                    member.getPlayerId(),
                    player == null ? "球员#" + member.getPlayerId() : player.name(),
                    player == null ? null : player.jersey(),
                    member.getPosition() == null ? null : member.getPosition().code(),
                    member.getPosition() == null ? null : member.getPosition().label(),
                    Position.codeOrNull(member.getSecondaryPosition()),
                    Position.codeOrNull(member.getThirdPosition()),
                    player == null ? null : imageUrlSigner.signAvatar(player.avatarUrl()),
                    member.getRankNo(),
                    member.getAttendancePresent(),
                    member.getAttendanceTotal(),
                    member.getAttendanceRate(),
                    member.getStar(),
                    member.getWinRate(),
                    member.getGoals(),
                    member.getAssists());
        }).toList();
    }

    private Map<Long, PlayerSnapshot> loadPlayers(Long teamId, List<FixedGroupMember> members) {
        List<Long> playerIds = members.stream()
                .map(FixedGroupMember::getPlayerId).distinct().toList();
        if (playerIds.isEmpty()) {
            return Map.of();
        }
        return playerReadPort.findByIds(teamId, playerIds).stream()
                .collect(Collectors.toMap(PlayerSnapshot::id, Function.identity()));
    }

    private static List<Integer> sideGroupNos(List<MatchGroupingFixedGroup> mappings,
                                              Map<Long, Integer> groupNoById,
                                              int side, Long teamId) {
        return mappings.stream()
                .filter(mapping -> Objects.equals(mapping.getTeamId(), teamId)
                        && mapping.getSide() == side)
                .map(mapping -> groupNoById.get(mapping.getFixedGroupId()))
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
    }

    private static FixedGroupCycleStatus parseStatus(Integer status) {
        if (status == null) {
            return null;
        }
        try {
            return FixedGroupCycleStatus.of(status);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "周期状态不合法");
        }
    }

    private static FixedGroupCycleSummaryView summaryView(FixedGroupCycle cycle,
                                                           String generatedByName) {
        return new FixedGroupCycleSummaryView(
                cycle.getId(), cycle.getQuarter(),
                cycle.getStatus().code(), cycle.getStatus().label(),
                new FixedGroupStatsWindow(cycle.getStatsWindowStart(), cycle.getStatsWindowEnd()),
                cycle.getPublishedAt(), cycle.getGeneratedAt(),
                cycle.getGeneratedBy(), generatedByName);
    }
}
