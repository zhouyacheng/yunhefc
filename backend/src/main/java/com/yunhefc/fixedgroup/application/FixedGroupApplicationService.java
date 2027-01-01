package com.yunhefc.fixedgroup.application;

import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.FixedGroupPublishedEvent;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerRosterSnapshot;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import com.yunhefc.fixedgroup.domain.FixedGroupAlgorithm;
import com.yunhefc.fixedgroup.domain.FixedGroupAssignment;
import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import com.yunhefc.fixedgroup.domain.FixedGroupCycleStatus;
import com.yunhefc.fixedgroup.domain.FixedGroupDraft;
import com.yunhefc.fixedgroup.domain.FixedGroupFingerprint;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import com.yunhefc.fixedgroup.domain.FixedGroupMembership;
import com.yunhefc.fixedgroup.domain.FixedGroupNames;
import com.yunhefc.fixedgroup.domain.FixedGroupPlayerStat;
import com.yunhefc.fixedgroup.domain.FixedGroupRankedPlayer;
import com.yunhefc.fixedgroup.domain.FixedGroupRules;
import com.yunhefc.fixedgroup.domain.FixedGroupSwap;
import com.yunhefc.fixedgroup.domain.FixedGroupWarnings;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupCycleMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupMemberMapper;
import com.yunhefc.fixedgroup.infrastructure.FixedGroupSwapMapper;
import com.yunhefc.infra.outbox.OutboxService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 季度固定小组生成与公示状态机（P-191 实施票 04）。
 *
 * <p>覆盖草稿生成/重生成、草稿调整、公示与固定组梯队内跨组等额互换；控制器与权限校验
 * 由接口票（FGR-01~08）接入。周期仅允许草稿→已公示，公示后成员不可增删，也不提供删除。
 */
@Service
@RequiredArgsConstructor
public class FixedGroupApplicationService {

    private static final Logger log = LoggerFactory.getLogger(FixedGroupApplicationService.class);
    private static final String TARGET_TYPE = "FIXED_GROUP_CYCLE";
    private static final String AGGREGATE_TYPE = "FIXED_GROUP";

    private final FixedGroupCycleMapper cycleMapper;
    private final FixedGroupMapper groupMapper;
    private final FixedGroupMemberMapper memberMapper;
    private final FixedGroupSwapMapper swapMapper;
    private final FixedGroupStatisticsApplicationService statisticsService;
    private final PlayerReadPort playerReadPort;
    private final TeamReadPort teamReadPort;
    private final AuditRecorder auditRecorder;
    private final OutboxService outboxService;

    /**
     * FGR-04 手动生成/重生成草稿；缺省目标为下一自然季度。
     *
     * <p>已公示周期 40923；已有草稿需 {@code confirm=true} 覆盖；在册不足 2 组 40925。
     */
    @Transactional
    public FixedGroupCycleDetail generate(String quarter, Boolean confirm) {
        AuthPrincipal principal = CurrentUser.principal();
        FixedGroupWindow window = windowOf(quarter);
        FixedGroupCycle existing = cycleMapper.selectByTeamAndQuarter(
                principal.teamId(), window.quarter());
        if (existing != null) {
            requireDraft(existing, "季度固定小组已公示，不能重新生成");
            if (!Boolean.TRUE.equals(confirm)) {
                throw new BusinessException(ErrorCode.CONFIRM_REQUIRED,
                        "该季度已有草稿，重新生成需要确认");
            }
        }
        Map<String, Object> before = existing == null ? null : snapshotOf(existing);
        FixedGroupStatisticsResult statistics = statisticsService.compute(window, null);
        PersistedDraft draft;
        try {
            draft = persistDraft(window, statistics, principal.teamId(),
                    principal.userId(), existing);
        } catch (DuplicateKeyException exception) {
            // 与 Quartz 或另一次手动生成并发撞 (team_id, quarter) 唯一键。
            throw new BusinessException(ErrorCode.CONFIRM_REQUIRED,
                    "该季度已有草稿，请刷新后重试");
        }
        auditRecorder.recordCurrent("FIXED_GROUP_GENERATE", TARGET_TYPE, draft.cycle().getId(),
                before, snapshot(draft.cycle(), draft.groups(), draft.members()));
        log.info("fixed group draft generated, quarter={}, groups={}, operator={}",
                window.quarter(), draft.groups().size(), principal.userId());
        return buildDetail(draft.cycle(), draft.groups(), draft.members());
    }

    /**
     * 定时任务入口：目标季度已存在周期或名单不足 2 组时跳过，不覆盖管理员调整过的草稿。
     */
    @Transactional
    public void generateScheduled(String quarter) {
        FixedGroupWindow window = windowOf(quarter);
        Long teamId = teamReadPort.currentTeamId();
        if (cycleMapper.selectByTeamAndQuarter(teamId, window.quarter()) != null) {
            log.info("fixed group cycle already exists, skip scheduled generation, quarter={}",
                    window.quarter());
            return;
        }
        FixedGroupStatisticsResult statistics;
        try {
            statistics = statisticsService.compute(window, null);
            FixedGroupRules.groupCount(statistics.ranking().size());
        } catch (BusinessException exception) {
            if (exception.errorCode() != ErrorCode.FIXED_GROUP_ROSTER_INVALID) {
                throw exception;
            }
            log.warn("fixed group draft skipped, quarter={}, reason={}",
                    window.quarter(), exception.getMessage());
            return;
        }
        PersistedDraft draft;
        try {
            draft = persistDraft(window, statistics, teamId, null, null);
        } catch (DuplicateKeyException exception) {
            log.info("fixed group cycle created concurrently, skip scheduled generation, quarter={}",
                    window.quarter());
            return;
        }
        auditRecorder.record(teamId, null, AuditRecorder.SYSTEM_ACTOR_NAME,
                "FIXED_GROUP_GENERATE", TARGET_TYPE, draft.cycle().getId(),
                null, snapshot(draft.cycle(), draft.groups(), draft.members()));
        log.info("fixed group draft generated by schedule, quarter={}, groups={}",
                window.quarter(), draft.groups().size());
    }

    /**
     * FGR-05 草稿调整：只重排归属，不改统计快照与成员集合；名单指纹变化 40925。
     */
    @Transactional
    public FixedGroupCycleDetail adjust(Long cycleId, List<FixedGroupAssignment> groups,
                                        List<Long> pool, String expectedFingerprint) {
        AuthPrincipal principal = CurrentUser.principal();
        FixedGroupCycle cycle = lockCycle(principal.teamId(), cycleId);
        requireDraft(cycle, "季度固定小组已公示，不能调整");
        List<FixedGroupMember> members = memberMapper.selectByCycleId(cycleId);
        Set<Long> memberIds = members.stream()
                .map(FixedGroupMember::getPlayerId)
                .collect(Collectors.toSet());
        String currentFingerprint = FixedGroupFingerprint.of(
                playerReadPort.findActiveRoster(principal.teamId()).stream()
                        .map(PlayerRosterSnapshot::id)
                        .toList());
        if (!Objects.equals(currentFingerprint, cycle.getRosterFingerprint())
                || !Objects.equals(expectedFingerprint, cycle.getRosterFingerprint())) {
            throw new BusinessException(ErrorCode.FIXED_GROUP_ROSTER_INVALID,
                    "固定小组名单已变化，请重新生成");
        }

        List<FixedGroup> fixedGroups = groupMapper.selectByCycleId(cycleId);
        FixedGroupRules.validateAdjustment(groups, pool, memberIds, fixedGroups.size());
        Map<String, Object> before = snapshot(cycle, fixedGroups, members);

        Map<Integer, Long> groupIds = groupIdsByNo(fixedGroups);
        // 先全部归入机动池，再按组批量写入；pool 的玩家由此天然保持 group_id=NULL。
        memberMapper.clearGroups(cycleId);
        for (FixedGroupAssignment assignment : groups) {
            if (!assignment.playerIds().isEmpty()) {
                memberMapper.assignGroup(cycleId, groupIds.get(assignment.groupNo()),
                        assignment.playerIds());
            }
        }

        List<FixedGroupMember> updated = memberMapper.selectByCycleId(cycleId);
        auditRecorder.recordCurrent("FIXED_GROUP_ADJUST", TARGET_TYPE, cycleId,
                before, snapshot(cycle, fixedGroups, updated));
        log.info("fixed group draft adjusted, cycleId={}, operator={}",
                cycleId, principal.userId());
        return buildDetail(cycle, fixedGroups, updated);
    }

    /**
     * FGR-06 公示：固定组成员第一位置必填、已填写的第二/第三位置互不相同，不合法时 40925 并列出球员；
     * 缺少第二/第三位置不阻断；同事务写 Outbox 通知 17。
     */
    @Transactional
    public FixedGroupCycleDetail publish(Long cycleId) {
        AuthPrincipal principal = CurrentUser.principal();
        FixedGroupCycle cycle = lockCycle(principal.teamId(), cycleId);
        requireDraft(cycle, "季度固定小组已公示，不能重复公示");

        List<FixedGroup> groups = groupMapper.selectByCycleId(cycleId);
        List<FixedGroupMember> members = memberMapper.selectByCycleId(cycleId);
        List<Long> invalid = FixedGroupRules.invalidPositions(
                memberships(groups, members), stats(members));
        if (!invalid.isEmpty()) {
            Map<Long, String> names = loadNames(principal.teamId(), invalid);
            String listed = invalid.stream()
                    .map(playerId -> names.getOrDefault(playerId, "球员#" + playerId))
                    .collect(Collectors.joining("、"));
            throw new BusinessException(ErrorCode.FIXED_GROUP_ROSTER_INVALID,
                    "固定组成员位置不合法：" + listed);
        }

        Map<String, Object> before = snapshot(cycle, groups, members);
        LocalDateTime now = ShanghaiTime.now();
        if (cycleMapper.publish(cycleId, principal.userId(), now) == 0) {
            throw new BusinessException(ErrorCode.FIXED_GROUP_LOCKED,
                    "季度固定小组已公示，不能重复公示");
        }
        cycle.setStatus(FixedGroupCycleStatus.PUBLISHED);
        cycle.setPublishedBy(principal.userId());
        cycle.setPublishedAt(now);
        outboxService.append(principal.teamId(), AGGREGATE_TYPE, cycleId,
                EventTypes.FIXED_GROUP_PUBLISHED,
                new FixedGroupPublishedEvent(cycleId, cycle.getQuarter()));
        auditRecorder.recordCurrent("FIXED_GROUP_PUBLISH", TARGET_TYPE, cycleId,
                before, snapshot(cycle, groups, members));
        log.info("fixed group published, cycleId={}, quarter={}, operator={}",
                cycleId, cycle.getQuarter(), principal.userId());
        return buildDetail(cycle, groups, members);
    }

    /**
     * FGR-07 等额互换：仅已公示，两个不同固定组各出一人对调归属并留痕；不动机动池。
     */
    @Transactional
    public FixedGroupCycleDetail swap(Long cycleId, int outGroupNo, Long outPlayerId,
                                      int inGroupNo, Long inPlayerId) {
        AuthPrincipal principal = CurrentUser.principal();
        FixedGroupCycle cycle = lockCycle(principal.teamId(), cycleId);
        if (cycle.getStatus() != FixedGroupCycleStatus.PUBLISHED) {
            throw swapInvalid("季度固定小组未公示，不能互换");
        }
        if (outGroupNo == inGroupNo) {
            throw swapInvalid("等额互换需为两个不同的固定组");
        }
        List<FixedGroup> groups = groupMapper.selectByCycleId(cycleId);
        Map<Integer, Long> groupIds = groupIdsByNo(groups);
        Long outGroupId = groupIds.get(outGroupNo);
        Long inGroupId = groupIds.get(inGroupNo);
        if (outGroupId == null || inGroupId == null) {
            throw swapInvalid("等额互换的固定组不存在");
        }

        List<FixedGroupMember> members = memberMapper.selectByCycleId(cycleId);
        Map<Long, FixedGroupMember> byPlayer = members.stream()
                .collect(Collectors.toMap(FixedGroupMember::getPlayerId, Function.identity()));
        FixedGroupMember out = byPlayer.get(outPlayerId);
        FixedGroupMember in = byPlayer.get(inPlayerId);
        if (out == null || in == null
                || !outGroupId.equals(out.getGroupId())
                || !inGroupId.equals(in.getGroupId())) {
            throw swapInvalid("等额互换双方必须是两个不同固定组的成员");
        }

        Map<String, Object> before = snapshot(cycle, groups, members);
        memberMapper.updateGroupByPlayer(cycleId, outPlayerId, inGroupId);
        memberMapper.updateGroupByPlayer(cycleId, inPlayerId, outGroupId);

        LocalDateTime now = ShanghaiTime.now();
        FixedGroupSwap swap = new FixedGroupSwap();
        swap.setTeamId(principal.teamId());
        swap.setCycleId(cycleId);
        swap.setOutGroupId(outGroupId);
        swap.setInGroupId(inGroupId);
        swap.setOutPlayerId(outPlayerId);
        swap.setInPlayerId(inPlayerId);
        swap.setOperatedBy(principal.userId());
        swap.setOperatedAt(now);
        swap.setIsDeleted(0);
        swapMapper.insert(swap);

        List<FixedGroupMember> updated = memberMapper.selectByCycleId(cycleId);
        auditRecorder.recordCurrent("FIXED_GROUP_SWAP", TARGET_TYPE, cycleId,
                before, snapshot(cycle, groups, updated));
        log.info("fixed group swapped, cycleId={}, outGroup={}, inGroup={}, operator={}",
                cycleId, outGroupNo, inGroupNo, principal.userId());
        return buildDetail(cycle, groups, updated);
    }

    /**
     * FGR-03 周期详情；不存在或其他球队返回 404。
     */
    @Transactional(readOnly = true)
    public FixedGroupCycleDetail detail(Long cycleId) {
        AuthPrincipal principal = CurrentUser.principal();
        FixedGroupCycle cycle = cycleMapper.selectByIdAndTeam(cycleId, principal.teamId());
        if (cycle == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "季度固定小组不存在");
        }
        return buildDetail(cycle, groupMapper.selectByCycleId(cycleId),
                memberMapper.selectByCycleId(cycleId));
    }

    private PersistedDraft persistDraft(FixedGroupWindow window,
                                        FixedGroupStatisticsResult statistics,
                                        Long teamId,
                                        Long generatedBy,
                                        FixedGroupCycle existing) {
        FixedGroupDraft draft = FixedGroupAlgorithm.assign(
                statistics.ranking(), statistics.seed());
        String fingerprint = FixedGroupFingerprint.of(statistics.ranking().stream()
                .map(player -> player.player().playerId())
                .toList());
        LocalDateTime now = ShanghaiTime.now();

        FixedGroupCycle cycle;
        if (existing == null) {
            cycle = new FixedGroupCycle();
            cycle.setTeamId(teamId);
            cycle.setQuarter(window.quarter());
            cycle.setStatsWindowStart(window.windowStart());
            cycle.setStatsWindowEnd(window.statsDate());
            cycle.setStatus(FixedGroupCycleStatus.DRAFT);
            cycle.setSeed(statistics.seed());
            cycle.setRosterFingerprint(fingerprint);
            cycle.setGeneratedBy(generatedBy);
            cycle.setGeneratedAt(now);
            cycle.setIsDeleted(0);
            cycleMapper.insert(cycle);
        } else {
            cycle = existing;
            if (cycleMapper.overwriteDraft(cycle.getId(), window.windowStart(), window.statsDate(),
                    statistics.seed(), fingerprint, generatedBy, now) == 0) {
                throw new BusinessException(ErrorCode.FIXED_GROUP_LOCKED,
                        "季度固定小组已公示，不能重新生成");
            }
            cycle.setStatsWindowStart(window.windowStart());
            cycle.setStatsWindowEnd(window.statsDate());
            cycle.setSeed(statistics.seed());
            cycle.setRosterFingerprint(fingerprint);
            cycle.setGeneratedBy(generatedBy);
            cycle.setGeneratedAt(now);
            groupMapper.deleteByCycleId(cycle.getId());
            memberMapper.deleteByCycleId(cycle.getId());
        }

        List<FixedGroup> draftGroups = new ArrayList<>();
        for (FixedGroupDraft.FixedGroupDraftGroup draftGroup : draft.groups()) {
            FixedGroup group = new FixedGroup();
            group.setTeamId(teamId);
            group.setCycleId(cycle.getId());
            group.setGroupNo(draftGroup.groupNo());
            group.setName(FixedGroupNames.name(draftGroup.groupNo()));
            group.setIsDeleted(0);
            draftGroups.add(group);
        }
        if (!draftGroups.isEmpty()) {
            groupMapper.insertBatch(draftGroups);
        }
        // 批量插入不回填自增 ID，回读一次拿到组 ID 供成员行绑定。
        List<FixedGroup> groups = groupMapper.selectByCycleId(cycle.getId());
        Map<Integer, Long> groupIds = groupIdsByNo(groups);

        Map<Long, FixedGroupRankedPlayer> rankedByPlayer = statistics.ranking().stream()
                .collect(Collectors.toMap(player -> player.player().playerId(),
                        Function.identity()));
        List<FixedGroupMember> members = new ArrayList<>();
        for (FixedGroupDraft.FixedGroupDraftGroup draftGroup : draft.groups()) {
            for (Long playerId : draftGroup.playerIds()) {
                members.add(toMember(cycle, groupIds.get(draftGroup.groupNo()), playerId,
                        rankedByPlayer.get(playerId)));
            }
        }
        for (Long playerId : draft.pool()) {
            members.add(toMember(cycle, null, playerId, rankedByPlayer.get(playerId)));
        }
        if (!members.isEmpty()) {
            memberMapper.insertBatch(members);
        }
        return new PersistedDraft(cycle, groups, members);
    }

    private static FixedGroupMember toMember(FixedGroupCycle cycle, Long groupId, Long playerId,
                                           FixedGroupRankedPlayer ranked) {
        FixedGroupPlayerStat stat = ranked.player();
        FixedGroupMember member = new FixedGroupMember();
        member.setTeamId(cycle.getTeamId());
        member.setCycleId(cycle.getId());
        member.setGroupId(groupId);
        member.setPlayerId(playerId);
        member.setRankNo(ranked.rankNo());
        member.setAttendancePresent(stat.attendancePresent());
        member.setAttendanceTotal(stat.attendanceTotal());
        member.setAttendanceRate(stat.attendanceRate());
        member.setStar(stat.star());
        member.setWinRate(stat.winRate());
        member.setGoals(stat.goals());
        member.setAssists(stat.assists());
        member.setPosition(Position.of(stat.position()));
        member.setSecondaryPosition(stat.secondaryPosition() == null
                ? null : Position.of(stat.secondaryPosition()));
        member.setThirdPosition(stat.thirdPosition() == null
                ? null : Position.of(stat.thirdPosition()));
        member.setIsDeleted(0);
        return member;
    }

    private FixedGroupCycleDetail buildDetail(FixedGroupCycle cycle, List<FixedGroup> groups,
                                              List<FixedGroupMember> members) {
        List<FixedGroupMembership> memberships = memberships(groups, members);
        Map<Long, FixedGroupPlayerStat> stats = stats(members);
        List<Long> missingThreePositions =
                FixedGroupRules.missingThreePositions(memberships, stats);
        Map<Long, String> names = missingThreePositions.isEmpty()
                ? Map.of() : loadNames(cycle.getTeamId(), missingThreePositions);
        List<String> warnings = FixedGroupWarnings.compute(
                groups.size(), memberships, stats, names);

        List<FixedGroupCycleDetail.FixedGroupGroupView> groupViews = groups.stream()
                .sorted(Comparator.comparingInt(FixedGroup::getGroupNo))
                .map(group -> new FixedGroupCycleDetail.FixedGroupGroupView(
                        group.getId(), group.getGroupNo(), group.getName(),
                        members.stream()
                                .filter(member -> Objects.equals(member.getGroupId(), group.getId()))
                                .sorted(Comparator.comparingInt(FixedGroupMember::getRankNo))
                                .toList()))
                .toList();
        List<FixedGroupMember> pool = members.stream()
                .filter(member -> member.getGroupId() == null)
                .sorted(Comparator.comparingInt(FixedGroupMember::getRankNo))
                .toList();
        return new FixedGroupCycleDetail(cycle, groupViews, pool, warnings);
    }

    private static Map<Integer, Long> groupIdsByNo(List<FixedGroup> groups) {
        return groups.stream()
                .collect(Collectors.toMap(FixedGroup::getGroupNo, FixedGroup::getId));
    }

    private static List<FixedGroupMembership> memberships(List<FixedGroup> groups,
                                                          List<FixedGroupMember> members) {
        Map<Long, Integer> groupNoById = groups.stream()
                .collect(Collectors.toMap(FixedGroup::getId, FixedGroup::getGroupNo));
        return members.stream()
                .filter(member -> member.getGroupId() != null)
                .map(member -> new FixedGroupMembership(
                        groupNoById.getOrDefault(member.getGroupId(), 0), member.getPlayerId()))
                .filter(membership -> membership.groupNo() > 0)
                .toList();
    }

    private static Map<Long, FixedGroupPlayerStat> stats(List<FixedGroupMember> members) {
        return members.stream()
                .collect(Collectors.toMap(FixedGroupMember::getPlayerId,
                        FixedGroupApplicationService::toStat));
    }

    private static FixedGroupPlayerStat toStat(FixedGroupMember member) {
        return new FixedGroupPlayerStat(
                member.getPlayerId(),
                zeroIfNull(member.getAttendancePresent()),
                zeroIfNull(member.getAttendanceTotal()),
                member.getAttendanceRate(),
                member.getStar(),
                member.getWinRate(),
                zeroIfNull(member.getGoals()),
                zeroIfNull(member.getAssists()),
                member.getPosition() == null ? -1 : member.getPosition().code(),
                member.getSecondaryPosition() == null ? null : member.getSecondaryPosition().code(),
                member.getThirdPosition() == null ? null : member.getThirdPosition().code());
    }

    private static int zeroIfNull(Integer number) {
        return number == null ? 0 : number;
    }

    private Map<String, Object> snapshotOf(FixedGroupCycle cycle) {
        return snapshot(cycle, groupMapper.selectByCycleId(cycle.getId()),
                memberMapper.selectByCycleId(cycle.getId()));
    }

    private static Map<String, Object> snapshot(FixedGroupCycle cycle, List<FixedGroup> groups,
                                                List<FixedGroupMember> members) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("quarter", cycle.getQuarter());
        values.put("status", cycle.getStatus() == null ? null : cycle.getStatus().code());
        values.put("seed", cycle.getSeed());
        values.put("rosterFingerprint", cycle.getRosterFingerprint());
        values.put("statsWindowStart", cycle.getStatsWindowStart());
        values.put("statsWindowEnd", cycle.getStatsWindowEnd());
        values.put("groups", groups.stream()
                .sorted(Comparator.comparingInt(FixedGroup::getGroupNo))
                .map(group -> {
                    Map<String, Object> value = new LinkedHashMap<>();
                    value.put("groupNo", group.getGroupNo());
                    value.put("playerIds", members.stream()
                            .filter(member -> Objects.equals(member.getGroupId(), group.getId()))
                            .map(FixedGroupMember::getPlayerId)
                            .sorted()
                            .toList());
                    return value;
                })
                .toList());
        values.put("pool", members.stream()
                .filter(member -> member.getGroupId() == null)
                .sorted(Comparator.comparingInt(FixedGroupMember::getRankNo))
                .map(FixedGroupMember::getPlayerId)
                .toList());
        return values;
    }

    private Map<Long, String> loadNames(Long teamId, List<Long> playerIds) {
        if (playerIds.isEmpty()) {
            return Map.of();
        }
        return playerReadPort.findByIds(teamId, playerIds).stream()
                .collect(Collectors.toMap(PlayerSnapshot::id, PlayerSnapshot::name));
    }

    private FixedGroupCycle lockCycle(Long teamId, Long cycleId) {
        FixedGroupCycle cycle = cycleMapper.lockById(cycleId, teamId);
        if (cycle == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "季度固定小组不存在");
        }
        return cycle;
    }

    private static void requireDraft(FixedGroupCycle cycle, String message) {
        if (cycle.getStatus() != FixedGroupCycleStatus.DRAFT) {
            throw new BusinessException(ErrorCode.FIXED_GROUP_LOCKED, message);
        }
    }

    private static FixedGroupWindow windowOf(String quarter) {
        if (quarter == null || quarter.isBlank()) {
            return FixedGroupWindow.ofNextQuarter(ShanghaiTime.now().toLocalDate());
        }
        return FixedGroupWindow.ofQuarter(quarter.trim());
    }

    private static BusinessException swapInvalid(String message) {
        return new BusinessException(ErrorCode.FIXED_GROUP_SWAP_INVALID, message);
    }

    private record PersistedDraft(FixedGroupCycle cycle, List<FixedGroup> groups,
                                  List<FixedGroupMember> members) {
    }
}
