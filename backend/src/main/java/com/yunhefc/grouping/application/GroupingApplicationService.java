package com.yunhefc.grouping.application;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.contracts.fixedgroup.FixedGroupCycleMember;
import com.yunhefc.contracts.fixedgroup.FixedGroupCycleSnapshot;
import com.yunhefc.contracts.fixedgroup.FixedGroupDefinition;
import com.yunhefc.contracts.fixedgroup.FixedGroupMatchPort;
import com.yunhefc.contracts.fixedgroup.FixedGroupReadPort;
import com.yunhefc.contracts.fixedgroup.FixedGroupRef;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.Position;
import com.yunhefc.contracts.registration.ConfirmedRegistration;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.security.UserAccountReadPort;
import com.yunhefc.contracts.security.UserAccountSnapshot;
import com.yunhefc.grouping.domain.AssignedPlayer;
import com.yunhefc.grouping.domain.FixedGroupFillPlanner;
import com.yunhefc.grouping.domain.GroupingAlgorithm;
import com.yunhefc.grouping.domain.GroupingAssignment;
import com.yunhefc.grouping.domain.GroupingCandidate;
import com.yunhefc.grouping.domain.GroupingCandidates;
import com.yunhefc.grouping.domain.GroupingRandom;
import com.yunhefc.grouping.domain.GroupingScore;
import com.yunhefc.grouping.domain.GroupingScoreCalculator;
import com.yunhefc.grouping.domain.GroupingStrategy;
import com.yunhefc.grouping.domain.GroupingWarnings;
import com.yunhefc.grouping.domain.MatchGrouping;
import com.yunhefc.grouping.domain.MatchGroupingPlayer;
import com.yunhefc.grouping.domain.RosterFingerprint;
import com.yunhefc.grouping.dto.GroupingDtos.FixedGroupFillView;
import com.yunhefc.grouping.dto.GroupingDtos.FixedGroupRefView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupedPlayerView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingAdjustRequest;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingCaptainsRequest;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingAdminView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingClearResponse;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingFixedGroupsRequest;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingFixedGroupsView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingRosterDiffView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingSaveRequest;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingSaveResponse;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingScoresView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingSnapshotView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingTeamsView;
import com.yunhefc.grouping.dto.GroupingDtos.GroupingView;
import com.yunhefc.grouping.infrastructure.MatchGroupingMapper;
import com.yunhefc.grouping.infrastructure.MatchGroupingPlayerMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class GroupingApplicationService {

    private static final Logger log = LoggerFactory.getLogger(GroupingApplicationService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int LOCKED = 2;
    /** 定时任务没有登录用户；分组 created_by 非空，0 表示系统生成。 */
    private static final long SYSTEM_CREATED_BY = 0L;
    private static final String AUDIT_ACTION_GENERATE = "grouping.generate";
    private static final int TEAM_A = 0;
    private static final int TEAM_B = 1;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    // 分组已改为纯星级：历史权重列保留，固定写入手动 100 / 自动 0。
    private static final BigDecimal LEGACY_MANUAL_WEIGHT = new BigDecimal("100.00");
    private static final BigDecimal LEGACY_AUTO_WEIGHT = new BigDecimal("0.00");

    private final MatchGroupingMapper groupingMapper;
    private final MatchGroupingPlayerMapper groupingPlayerMapper;
    private final MatchReadPort matchReadPort;
    private final RegistrationReadPort registrationReadPort;
    private final PlayerReadPort playerReadPort;
    private final UserAccountReadPort userAccountReadPort;
    private final FixedGroupReadPort fixedGroupReadPort;
    private final FixedGroupMatchPort fixedGroupMatchPort;
    private final AuditRecorder auditRecorder;

    @Transactional(readOnly = true)
    public GroupingView viewForPlayer(Long matchId) {
        // C 端与小程序只展示已保存分组；未保存草稿按未生成返回空，草稿仅管理端可见。
        ReadModel model = readModel(matchId, ReadAudience.PLAYER);
        return new GroupingView(model.teams(), model.diff(),
                model.warnings(), model.savedAt(), model.strategy(), model.strategyLabel(),
                model.fixedGroups(), model.fills());
    }

    @Transactional(readOnly = true)
    public GroupingAdminView adminView(Long matchId) {
        ReadModel model = readModel(matchId, ReadAudience.ADMIN);
        return new GroupingAdminView(model.teams(), model.diff(),
                model.warnings(), model.savedAt(), model.scores(), model.rosterFingerprint(),
                model.generatedAt(), model.ungroupedPlayerIds(), model.rosterDiff(),
                model.strategy(), model.strategyLabel(), model.fixedGroups(), model.fills());
    }

    /**
     * GRP-03：仅锁定状态的队内/训练赛；候选不足、覆盖确认与状态门按固定优先级校验。
     */
    @Transactional
    public GroupingAdminView generate(Long matchId, Boolean confirm, Integer strategyCode,
                                      GroupingFixedGroupsRequest fixedGroups) {
        GroupingStrategy strategy = parseStrategy(strategyCode);
        AuthPrincipal principal = CurrentUser.principal();
        MatchSnapshot match = lockGroupingMatch(matchId);

        List<GroupingCandidate> candidates = loadCandidates(match);
        if (candidates.size() < 2) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "确认报名球员不足 2 人，无法分组");
        }

        MatchGrouping existing = groupingMapper.selectByMatchIncludingDeleted(matchId);
        boolean visible = visible(existing);
        if (visible && !Boolean.TRUE.equals(confirm)) {
            throw new BusinessException(ErrorCode.CONFIRM_REQUIRED, "已有分组，重新生成需要确认");
        }
        List<MatchGroupingPlayer> existingPlayers = visible
                ? groupingPlayerMapper.selectByGroupingId(existing.getId()) : List.of();
        Map<String, Object> before = visible ? auditSnapshot(existing, existingPlayers) : null;

        FixedGroupSelection fixedSelection = strategy == GroupingStrategy.FIXED_GROUPS
                ? selectFixedGroups(principal.teamId(), match, candidates, fixedGroups) : null;
        GroupingAssignment assignment = fixedSelection == null
                ? autoAssign(matchId, candidates, strategy)
                : fixedSelection.assignment();
        LocalDateTime now = ShanghaiTime.now();
        GeneratedGrouping generated = persistGenerated(existing, matchId, candidates,
                assignment, strategy, principal.userId(), now);
        MatchGrouping grouping = generated.grouping();
        List<String> warnings = generated.warnings();
        if (fixedSelection == null) {
            fixedGroupMatchPort.deleteSides(grouping.getId());
        } else {
            fixedGroupMatchPort.replaceSides(principal.teamId(), grouping.getId(),
                    fixedSelection.groupIdsBySide());
        }
        auditRecorder.recordCurrent(AUDIT_ACTION_GENERATE, "team_match", matchId,
                before, auditSnapshot(grouping, generated.rows()));
        log.info("分组已生成, matchId={}, candidates={}, strategy={}, warnings={}, operator={}",
                matchId, candidates.size(), strategy, warnings.size(), principal.userId());

        if (fixedSelection != null) {
            // 侧别组与补位来源从落库映射回读，保证响应与后续 C03/MP04 展示一致。
            return adminView(matchId);
        }

        BigDecimal sumA = sum(assignment.teamA());
        BigDecimal sumB = sum(assignment.teamB());
        return new GroupingAdminView(
                new GroupingTeamsView(teamView(assignment.teamA()), teamView(assignment.teamB())),
                sumA.subtract(sumB).abs().setScale(2, RoundingMode.HALF_UP),
                warnings,
                null,
                new GroupingScoresView(sumA, sumB,
                        sumA.subtract(sumB).abs().setScale(2, RoundingMode.HALF_UP)),
                generated.fingerprint(),
                now,
                List.of(),
                new GroupingRosterDiffView(false, List.of(), List.of()),
                strategy.code(),
                strategy.label(),
                null,
                null);
    }

    private static GroupingAssignment autoAssign(Long matchId,
                                                 List<GroupingCandidate> candidates,
                                                 GroupingStrategy strategy) {
        List<GroupingScore> scores = GroupingScoreCalculator.calculate(candidates);
        Map<Long, GroupingScore> scoreByPlayer = scores.stream()
                .collect(Collectors.toMap(GroupingScore::playerId, Function.identity()));
        List<AssignedPlayer> players = candidates.stream()
                .map(candidate -> new AssignedPlayer(candidate, scoreByPlayer.get(candidate.playerId())))
                .toList();
        long seed = SECURE_RANDOM.nextLong();
        log.info("开始生成分组, matchId={}, strategy={}, seed={}", matchId, strategy, seed);
        return GroupingAlgorithm.assign(players, GroupingRandom.seeded(seed), strategy);
    }

    /**
     * 自动分组：仅已锁定且未开赛的队内赛/训练赛，按星级均衡生成并直接保存；已有分组或候选不足 2 人跳过。
     * public 以便经 Spring 事务代理逐场开启独立事务并持有比赛行锁。
     *
     * @return 本次是否实际生成并保存
     */
    @Transactional
    public boolean autoGenerateForLockedMatch(Long matchId, Long teamId) {
        MatchSnapshot match = matchReadPort.lockForGrouping(matchId, teamId).orElse(null);
        if (match == null || !match.autoGroupEligible(ShanghaiTime.now())) {
            return false;
        }
        MatchGrouping existing = groupingMapper.selectByMatchIncludingDeleted(matchId);
        if (visible(existing)) {
            return false;
        }
        List<GroupingCandidate> candidates = loadCandidates(match);
        if (candidates.size() < 2) {
            return false;
        }

        GroupingAssignment assignment = autoAssign(matchId, candidates, GroupingStrategy.STAR_BALANCED);
        LocalDateTime now = ShanghaiTime.now();
        GeneratedGrouping generated = persistGenerated(existing, matchId, candidates, assignment,
                GroupingStrategy.STAR_BALANCED, SYSTEM_CREATED_BY, now);
        MatchGrouping grouping = generated.grouping();
        fixedGroupMatchPort.deleteSides(grouping.getId());
        groupingMapper.markSaved(grouping.getId(), now);
        grouping.setSavedAt(now);
        auditRecorder.record(match.teamId(), null, AuditRecorder.SYSTEM_ACTOR_NAME, AUDIT_ACTION_GENERATE,
                "team_match", matchId, null, auditSnapshot(grouping, generated.rows()));
        log.info("自动分组已生成, matchId={}, candidates={}, warnings={}",
                matchId, candidates.size(), generated.warnings().size());
        return true;
    }

    /** 生成、落库并回读成员与校准警告；固定组侧别映射由调用方按策略单独写入。 */
    private GeneratedGrouping persistGenerated(MatchGrouping existing, Long matchId,
                                               List<GroupingCandidate> candidates,
                                               GroupingAssignment assignment,
                                               GroupingStrategy strategy, Long userId,
                                               LocalDateTime now) {
        String fingerprint = RosterFingerprint.of(candidateIds(candidates));
        MatchGrouping grouping = persist(existing, matchId, fingerprint, now,
                userId, assignment, strategy);
        List<MatchGroupingPlayer> rows = groupingPlayerMapper.selectByGroupingId(grouping.getId());
        List<String> warnings = GroupingWarnings.compute(
                assignment.teamA(), assignment.teamB(), candidates);
        return new GeneratedGrouping(grouping, fingerprint, rows, warnings);
    }

    /**
     * GRP-03 策略 2：每侧 1–4 个已公示固定组（P-193），按本场 CONFIRMED 名单判定缺席并从机动池补位。
     */
    private FixedGroupSelection selectFixedGroups(Long teamId, MatchSnapshot match,
                                                  List<GroupingCandidate> candidates,
                                                  GroupingFixedGroupsRequest request) {
        if (request == null || request.teamA() == null || request.teamB() == null) {
            throw validate("按固定小组生成时必须选择固定组");
        }
        List<Long> sideAIds = request.teamA().stream()
                .filter(Objects::nonNull).toList();
        List<Long> sideBIds = request.teamB().stream()
                .filter(Objects::nonNull).toList();
        if (sideAIds.isEmpty() || sideAIds.size() > 4
                || sideBIds.isEmpty() || sideBIds.size() > 4) {
            throw validate("每队需选择 1–4 个固定组");
        }
        Set<Long> selected = new LinkedHashSet<>(sideAIds);
        selected.addAll(sideBIds);
        if (selected.size() != sideAIds.size() + sideBIds.size()) {
            throw validate("固定组不能重复选择");
        }
        if (match.startAt() == null) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "比赛开赛时间缺失，无法按固定小组生成");
        }
        LocalDate matchDate = match.startAt().toLocalDate();
        FixedGroupCycleSnapshot cycle = fixedGroupReadPort.findPublishedCycle(teamId, matchDate)
                .orElseThrow(() -> new BusinessException(ErrorCode.FIXED_GROUP_NOT_PUBLISHED,
                        "比赛所在季度固定小组未公示或不存在已公示周期"));
        Map<Long, FixedGroupDefinition> groupById = cycle.groups().stream()
                .collect(Collectors.toMap(FixedGroupDefinition::id, Function.identity()));
        if (!groupById.keySet().containsAll(selected)) {
            throw validate("固定组不属于当前已公示周期");
        }
        Map<Long, GroupingCandidate> candidateById = candidates.stream()
                .collect(Collectors.toMap(GroupingCandidate::playerId, Function.identity()));

        SideSeed sideA = sideSeed(groupById, sideAIds, candidateById);
        SideSeed sideB = sideSeed(groupById, sideBIds, candidateById);
        Set<Long> used = sideA.members().stream()
                .map(FixedGroupFillPlanner.Member::playerId)
                .collect(Collectors.toCollection(HashSet::new));
        sideB.members().stream().map(FixedGroupFillPlanner.Member::playerId).forEach(used::add);
        List<FixedGroupFillPlanner.Member> pool = cycle.pool().stream()
                .filter(member -> candidateById.containsKey(member.playerId()))
                .filter(member -> !used.contains(member.playerId()))
                .map(GroupingApplicationService::toFillMember)
                .toList();
        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                sideA.members(), sideB.members(), sideA.total(), sideB.total(), pool);
        if (selection.sideA().size() < 2 || selection.sideB().size() < 2) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "两队人数不足");
        }
        return new FixedGroupSelection(
                assignment(selection.sideA(), selection.sideB(), candidateById),
                Map.of(TEAM_A, sideAIds, TEAM_B, sideBIds));
    }

    private static SideSeed sideSeed(Map<Long, FixedGroupDefinition> groupById,
                                     List<Long> groupIds,
                                     Map<Long, GroupingCandidate> candidates) {
        Map<Long, FixedGroupCycleMember> members = new LinkedHashMap<>();
        for (Long groupId : groupIds) {
            for (FixedGroupCycleMember member : groupById.get(groupId).members()) {
                members.putIfAbsent(member.playerId(), member);
            }
        }
        List<FixedGroupFillPlanner.Member> seed = members.values().stream()
                .filter(member -> candidates.containsKey(member.playerId()))
                .map(GroupingApplicationService::toFillMember)
                .toList();
        return new SideSeed(members.size(), seed);
    }

    private static FixedGroupFillPlanner.Member toFillMember(FixedGroupCycleMember member) {
        return new FixedGroupFillPlanner.Member(
                member.playerId(), member.rankNo(), member.position(),
                member.secondaryPosition(), member.thirdPosition());
    }

    private static GroupingAssignment assignment(List<Long> sideAIds, List<Long> sideBIds,
                                                 Map<Long, GroupingCandidate> candidates) {
        List<GroupingCandidate> chosen = Stream.concat(
                        sideAIds.stream(), sideBIds.stream())
                .distinct()
                .map(candidates::get)
                .filter(Objects::nonNull)
                .toList();
        Map<Long, GroupingScore> scoreByPlayer = GroupingScoreCalculator.calculate(chosen).stream()
                .collect(Collectors.toMap(GroupingScore::playerId, Function.identity()));
        return new GroupingAssignment(
                assigned(sideAIds, candidates, scoreByPlayer),
                assigned(sideBIds, candidates, scoreByPlayer));
    }

    private static List<AssignedPlayer> assigned(List<Long> playerIds,
                                                 Map<Long, GroupingCandidate> candidates,
                                                 Map<Long, GroupingScore> scores) {
        return playerIds.stream()
                .filter(candidates::containsKey)
                .sorted()
                .map(id -> new AssignedPlayer(candidates.get(id), scores.get(id)))
                .toList();
    }

    /**
     * GRP-04：玩家手动划分必须覆盖当前候选池；名单变化或客户端指纹过期时拒绝，
     * 已保存分组被调整后回到草稿。
     */
    @Transactional
    public GroupingAdminView adjust(Long matchId, GroupingAdjustRequest request) {
        MatchSnapshot match = lockGroupingMatch(matchId);
        MatchGrouping grouping = groupingMapper.selectByMatchIncludingDeleted(matchId);
        if (!visible(grouping)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "尚未生成分组");
        }
        List<MatchGroupingPlayer> rows = groupingPlayerMapper.selectByGroupingId(grouping.getId());
        List<GroupingCandidate> candidates = loadCandidates(match);
        List<Long> candidateIds = candidateIds(candidates);
        String currentFingerprint = RosterFingerprint.of(candidateIds);
        if (!Objects.equals(currentFingerprint, grouping.getRosterFingerprint())
                || !Objects.equals(currentFingerprint, request.expectedFingerprint())) {
            throw new BusinessException(ErrorCode.GROUPING_FINGERPRINT_CONFLICT,
                    "分组名单已变化，请重新生成分组");
        }

        List<Long> teamAIds = request.teams().teamA();
        List<Long> teamBIds = request.teams().teamB();
        // 策略 2 只分组所选固定组成员与补位，玩家级 A/B 调整以当前分组名单为边界。
        boolean fixedGroups = GroupingStrategy.fromStoredCode(grouping.getStrategy())
                == GroupingStrategy.FIXED_GROUPS;
        List<Long> partitionIds = fixedGroups
                ? rows.stream().map(MatchGroupingPlayer::getPlayerId).distinct().sorted().toList()
                : candidateIds;
        validatePartition(partitionIds, teamAIds, teamBIds);

        Map<Long, Integer> currentTeams = rows.stream().collect(Collectors.toMap(
                MatchGroupingPlayer::getPlayerId, MatchGroupingPlayer::getTeam));
        if (currentTeams.size() != partitionIds.size()
                || !currentTeams.keySet().containsAll(partitionIds)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "分组数据与当前名单不一致，请重新生成分组");
        }
        Captains targetCaptains = resolveCaptains(
                request.captains(), teamAIds, teamBIds, rows);
        boolean unchanged = teamAIds.stream().allMatch(id -> currentTeams.get(id) == TEAM_A)
                && teamBIds.stream().allMatch(id -> currentTeams.get(id) == TEAM_B)
                && sameCaptains(rows, targetCaptains);
        if (unchanged) {
            return adminView(matchId);
        }
        if (grouping.getSavedAt() != null && !Boolean.TRUE.equals(request.confirm())) {
            throw new BusinessException(ErrorCode.CONFIRM_REQUIRED,
                    "已保存的分组调整后需要确认");
        }

        Map<String, Object> before = auditSnapshot(grouping, rows);
        groupingMapper.resetSavedAt(grouping.getId());
        grouping.setSavedAt(null);
        updateTeams(grouping.getId(), currentTeams, teamAIds, teamBIds);
        updateCaptains(grouping.getId(), targetCaptains);
        List<MatchGroupingPlayer> newRows = groupingPlayerMapper.selectByGroupingId(grouping.getId());
        auditRecorder.recordCurrent("grouping.adjust", "team_match", matchId,
                before, auditSnapshot(grouping, newRows));
        log.info("分组已调整, matchId={}, operator={}",
                matchId, CurrentUser.principal().userId());
        return adminView(matchId);
    }

    /**
     * GRP-05：保存只写 saved_at，保留生成时指纹；名单变化与均衡警告均需确认。
     */
    @Transactional
    public GroupingSaveResponse save(Long matchId, GroupingSaveRequest request) {
        MatchSnapshot match = lockGroupingMatch(matchId);
        MatchGrouping grouping = groupingMapper.selectByMatchIncludingDeleted(matchId);
        if (!visible(grouping)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "尚未生成分组");
        }
        if (!Objects.equals(grouping.getRosterFingerprint(), request.expectedFingerprint())) {
            throw new BusinessException(ErrorCode.GROUPING_FINGERPRINT_CONFLICT,
                    "分组名单已变化，请重新生成分组");
        }

        List<MatchGroupingPlayer> rows = groupingPlayerMapper.selectByGroupingId(grouping.getId());
        List<GroupingCandidate> candidates = loadCandidates(match);
        String currentFingerprint = RosterFingerprint.of(candidateIds(candidates));
        boolean rosterChanged = !Objects.equals(currentFingerprint, grouping.getRosterFingerprint());
        Map<Long, PlayerSnapshot> players = loadPlayers(match.teamId(),
                rows.stream().map(MatchGroupingPlayer::getPlayerId).toList());
        List<String> warnings = GroupingWarnings.compute(
                toAssigned(rows.stream().filter(row -> row.getTeam() == TEAM_A).toList(), players),
                toAssigned(rows.stream().filter(row -> row.getTeam() == TEAM_B).toList(), players),
                candidates);
        if ((rosterChanged || !warnings.isEmpty()) && !Boolean.TRUE.equals(request.confirm())) {
            throw new BusinessException(ErrorCode.CONFIRM_REQUIRED,
                    rosterChanged ? "名单已变化，保存需要确认" : "分组存在警告，保存需要确认");
        }

        Map<String, Object> before = auditSnapshot(grouping, rows);
        LocalDateTime now = ShanghaiTime.now();
        groupingMapper.markSaved(grouping.getId(), now);
        grouping.setSavedAt(now);
        auditRecorder.recordCurrent("grouping.save", "team_match", matchId,
                before, auditSnapshot(grouping, rows));
        log.info("分组已保存, matchId={}, operator={}",
                matchId, CurrentUser.principal().userId());
        GroupingStrategy strategy = GroupingStrategy.fromStoredCode(grouping.getStrategy());
        FixedGroupDetail fixedGroupDetail = strategy == GroupingStrategy.FIXED_GROUPS
                ? fixedGroupDetail(match.teamId(), grouping, rows, players) : null;
        return new GroupingSaveResponse(now, new GroupingSnapshotView(
                now, grouping.getRosterFingerprint(), toTeamsView(rows, players),
                strategy.code(), strategy.label(),
                fixedGroupDetail == null ? null : fixedGroupDetail.fixedGroups(),
                fixedGroupDetail == null ? null : fixedGroupDetail.fills()));
    }

    /**
     * GRP-06：物理删除成员行与主行；无分组时幂等成功且不写审计。
     */
    @Transactional
    public GroupingClearResponse clear(Long matchId) {
        lockGroupingMatch(matchId);
        MatchGrouping grouping = groupingMapper.selectByMatchIncludingDeleted(matchId);
        if (grouping == null) {
            return new GroupingClearResponse(true);
        }
        List<MatchGroupingPlayer> rows = groupingPlayerMapper.selectByGroupingId(grouping.getId());
        Map<String, Object> before = visible(grouping) ? auditSnapshot(grouping, rows) : null;
        fixedGroupMatchPort.deleteSides(grouping.getId());
        groupingPlayerMapper.deleteByGroupingId(grouping.getId());
        groupingMapper.deletePhysical(grouping.getId());
        if (before != null) {
            auditRecorder.recordCurrent("grouping.clear", "team_match", matchId, before, null);
            log.info("分组已清空, matchId={}, operator={}",
                    matchId, CurrentUser.principal().userId());
        }
        return new GroupingClearResponse(true);
    }

    /**
     * P-182 比赛删除级联：比赛行已锁定，物理删除该场分组与成员（沿用 GRP-06 口径）。
     */
    @Transactional
    public void deleteByLockedMatch(Long matchId) {
        MatchGrouping grouping = groupingMapper.selectByMatchIncludingDeleted(matchId);
        if (grouping == null) {
            return;
        }
        fixedGroupMatchPort.deleteSides(grouping.getId());
        groupingPlayerMapper.deleteByGroupingId(grouping.getId());
        groupingMapper.deletePhysical(grouping.getId());
    }

    /**
     * P-254 已结束比赛移除球员时将其移出分组成员；分组主行与其余成员保留。
     * 调用方须已锁定比赛行并处于同一事务。
     *
     * @return 是否实际移除了分组成员行
     */
    @Transactional
    public boolean removePlayerFromMatchGrouping(Long matchId, Long playerId) {
        MatchGrouping grouping = groupingMapper.selectByMatchIncludingDeleted(matchId);
        if (grouping == null) {
            return false;
        }
        boolean removed = groupingPlayerMapper.deleteByGroupingAndPlayer(
                grouping.getId(), playerId) > 0;
        if (removed) {
            log.info("球员已移出比赛分组, matchId={}, playerId={}",
                    matchId, playerId);
        }
        return removed;
    }

    private MatchSnapshot lockGroupingMatch(Long matchId) {
        AuthPrincipal principal = CurrentUser.principal();
        MatchSnapshot match = matchReadPort.lockForGrouping(matchId, principal.teamId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "比赛不存在"));
        requireInternal(match);
        if (match.status() == null || match.status() != LOCKED) {
            throw new BusinessException(ErrorCode.MATCH_STATE_CONFLICT,
                    "仅已锁定的比赛可以操作分组");
        }
        return match;
    }

    private static void validatePartition(List<Long> candidateIds,
                                          List<Long> teamAIds, List<Long> teamBIds) {
        Set<Long> candidates = new HashSet<>(candidateIds);
        Set<Long> seen = new HashSet<>();
        for (List<Long> team : List.of(teamAIds, teamBIds)) {
            for (Long playerId : team) {
                if (playerId == null || !candidates.contains(playerId)) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "分组包含未知或非候选球员");
                }
                if (!seen.add(playerId)) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "分组存在重复球员");
                }
            }
        }
        if (seen.size() != candidates.size()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "分组必须覆盖当前候选池的全部球员");
        }
    }

    private void updateTeams(Long groupingId, Map<Long, Integer> currentTeams,
                             List<Long> teamAIds, List<Long> teamBIds) {
        teamAIds.stream()
                .filter(playerId -> currentTeams.get(playerId) != TEAM_A)
                .forEach(playerId -> groupingPlayerMapper.updateTeam(
                        groupingId, playerId, TEAM_A));
        teamBIds.stream()
                .filter(playerId -> currentTeams.get(playerId) != TEAM_B)
                .forEach(playerId -> groupingPlayerMapper.updateTeam(
                        groupingId, playerId, TEAM_B));
    }

    /**
     * 目标队长：未传 captains 时保留仍在原队的既有队长（被移到他队自动清除）；
     * 传了则按请求全量替换，未提供的侧视为无队长。队长必须属于对应队伍。
     */
    private static Captains resolveCaptains(GroupingCaptainsRequest request,
                                            List<Long> teamAIds, List<Long> teamBIds,
                                            List<MatchGroupingPlayer> rows) {
        if (request == null) {
            Captains current = currentCaptains(rows);
            return new Captains(
                    current.teamA() != null && teamAIds.contains(current.teamA())
                            ? current.teamA() : null,
                    current.teamB() != null && teamBIds.contains(current.teamB())
                            ? current.teamB() : null);
        }
        if (request.teamA() != null && !teamAIds.contains(request.teamA())) {
            throw validate("队长必须属于对应队伍");
        }
        if (request.teamB() != null && !teamBIds.contains(request.teamB())) {
            throw validate("队长必须属于对应队伍");
        }
        return new Captains(request.teamA(), request.teamB());
    }

    private static Captains currentCaptains(List<MatchGroupingPlayer> rows) {
        Long teamA = null;
        Long teamB = null;
        for (MatchGroupingPlayer row : rows) {
            if (!isCaptain(row)) {
                continue;
            }
            if (row.getTeam() == TEAM_A) {
                teamA = row.getPlayerId();
            } else if (row.getTeam() == TEAM_B) {
                teamB = row.getPlayerId();
            }
        }
        return new Captains(teamA, teamB);
    }

    private static boolean sameCaptains(List<MatchGroupingPlayer> rows, Captains target) {
        return currentCaptains(rows).equals(target);
    }

    private void updateCaptains(Long groupingId, Captains target) {
        List<Long> captainIds = Stream.of(target.teamA(), target.teamB())
                .filter(Objects::nonNull).toList();
        if (captainIds.isEmpty()) {
            groupingPlayerMapper.clearCaptains(groupingId);
        } else {
            groupingPlayerMapper.syncCaptains(groupingId, captainIds);
        }
    }

    private static boolean isCaptain(MatchGroupingPlayer row) {
        return row.getIsCaptain() != null && row.getIsCaptain() == MatchGroupingPlayer.CAPTAIN;
    }

    private MatchGrouping persist(MatchGrouping existing, Long matchId,
                                  String fingerprint, LocalDateTime now, Long userId,
                                  GroupingAssignment assignment, GroupingStrategy strategy) {
        MatchGrouping grouping = existing == null ? new MatchGrouping() : existing;
        if (existing == null) {
            grouping.setMatchId(matchId);
            grouping.setCreatedBy(userId);
            grouping.setIsDeleted(0);
        } else {
            groupingMapper.overwrite(existing.getId(), strategy.code(),
                    LEGACY_MANUAL_WEIGHT, LEGACY_AUTO_WEIGHT, fingerprint, now, userId);
        }
        grouping.setStrategy(strategy.code());
        grouping.setManualWeight(LEGACY_MANUAL_WEIGHT);
        grouping.setAutoWeight(LEGACY_AUTO_WEIGHT);
        grouping.setRosterFingerprint(fingerprint);
        grouping.setGeneratedAt(now);
        grouping.setSavedAt(null);
        grouping.setIsDeleted(0);
        grouping.setCreatedBy(userId);
        if (existing == null) {
            groupingMapper.insert(grouping);
        }

        groupingPlayerMapper.deleteByGroupingId(grouping.getId());
        List<MatchGroupingPlayer> rows = new ArrayList<>();
        assignment.teamA().forEach(player -> rows.add(toRow(grouping.getId(), player, TEAM_A)));
        assignment.teamB().forEach(player -> rows.add(toRow(grouping.getId(), player, TEAM_B)));
        if (!rows.isEmpty()) {
            groupingPlayerMapper.insertBatch(rows);
        }
        return grouping;
    }

    private ReadModel readModel(Long matchId, ReadAudience audience) {
        AuthPrincipal principal = CurrentUser.principal();
        MatchSnapshot match = matchReadPort.findById(matchId)
                .filter(item -> Objects.equals(item.teamId(), principal.teamId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "比赛不存在"));
        requireInternal(match);
        List<GroupingCandidate> candidates = loadCandidates(match);

        MatchGrouping grouping = groupingMapper.selectByMatchIncludingDeleted(matchId);
        boolean visible = visible(grouping)
                && (audience == ReadAudience.ADMIN || grouping.getSavedAt() != null);
        List<MatchGroupingPlayer> rows = visible
                ? groupingPlayerMapper.selectByGroupingId(grouping.getId()) : List.of();
        Map<Long, PlayerSnapshot> players = loadPlayers(match.teamId(),
                rows.stream().map(MatchGroupingPlayer::getPlayerId).toList());
        List<Long> candidateIds = candidateIds(candidates);
        Set<Long> groupedIds = rows.stream().map(MatchGroupingPlayer::getPlayerId)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<Long> ungrouped = candidateIds.stream()
                .filter(id -> !groupedIds.contains(id))
                .toList();
        List<Long> added = visible ? ungrouped : List.of();
        List<Long> removed = visible
                ? groupedIds.stream().filter(id -> !candidateIds.contains(id)).sorted().toList()
                : List.of();
        String currentFingerprint = RosterFingerprint.of(candidateIds);
        boolean changed = visible && !currentFingerprint.equals(grouping.getRosterFingerprint());

        List<AssignedPlayer> teamA = toAssigned(rows.stream()
                .filter(row -> row.getTeam() == TEAM_A).toList(), players);
        List<AssignedPlayer> teamB = toAssigned(rows.stream()
                .filter(row -> row.getTeam() == TEAM_B).toList(), players);
        BigDecimal sumA = sum(teamA);
        BigDecimal sumB = sum(teamB);
        BigDecimal diff = sumA.subtract(sumB).abs().setScale(2, RoundingMode.HALF_UP);
        GroupingStrategy strategy = visible
                ? GroupingStrategy.fromStoredCode(grouping.getStrategy()) : null;
        FixedGroupDetail fixedGroupDetail = visible && strategy == GroupingStrategy.FIXED_GROUPS
                ? fixedGroupDetail(match.teamId(), grouping, rows, players) : null;

        return new ReadModel(
                visible ? toTeamsView(rows, players) : emptyTeams(),
                visible ? diff : ZERO,
                visible ? GroupingWarnings.compute(teamA, teamB, candidates) : List.of(),
                visible ? grouping.getSavedAt() : null,
                visible ? new GroupingScoresView(sumA, sumB, diff)
                        : new GroupingScoresView(ZERO, ZERO, ZERO),
                visible ? grouping.getRosterFingerprint() : null,
                visible ? grouping.getGeneratedAt() : null,
                ungrouped,
                visible
                        ? new GroupingRosterDiffView(changed, added, removed)
                        : new GroupingRosterDiffView(false, List.of(), List.of()),
                strategy == null ? null : strategy.code(),
                strategy == null ? null : strategy.label(),
                fixedGroupDetail == null ? null : fixedGroupDetail.fixedGroups(),
                fixedGroupDetail == null ? null : fixedGroupDetail.fills());
    }

    /**
     * 读侧侧别固定组与补位来源：侧别映射来自落库；补位球员由当前分组行与所选固定组成员比对得出，
     * 原因按同一补位规则重放（位置缺口优先于较少补入）。
     */
    private FixedGroupDetail fixedGroupDetail(Long teamId, MatchGrouping grouping,
                                              List<MatchGroupingPlayer> rows,
                                              Map<Long, PlayerSnapshot> players) {
        Map<Integer, List<FixedGroupRef>> sides =
                fixedGroupMatchPort.findSides(teamId, grouping.getId());
        if (sides.isEmpty()) {
            return new FixedGroupDetail(new GroupingFixedGroupsView(List.of(), List.of()), List.of());
        }
        GroupingFixedGroupsView view = new GroupingFixedGroupsView(
                refViews(sides.get(TEAM_A)), refViews(sides.get(TEAM_B)));
        Set<Long> groupIds = sides.values().stream().flatMap(List::stream)
                .map(FixedGroupRef::id).collect(Collectors.toCollection(LinkedHashSet::new));
        Optional<FixedGroupCycleSnapshot> cycle =
                fixedGroupReadPort.findCycleByGroupIds(teamId, groupIds);
        if (cycle.isEmpty()) {
            return new FixedGroupDetail(view, List.of());
        }
        Map<Long, FixedGroupCycleMember> memberById = new HashMap<>();
        for (FixedGroupDefinition group : cycle.get().groups()) {
            group.members().forEach(member -> memberById.put(member.playerId(), member));
        }
        cycle.get().pool().forEach(member -> memberById.putIfAbsent(member.playerId(), member));
        Map<Long, Set<Long>> groupMembers = cycle.get().groups().stream()
                .collect(Collectors.toMap(FixedGroupDefinition::id, group -> group.members().stream()
                        .map(FixedGroupCycleMember::playerId)
                        .collect(Collectors.toCollection(LinkedHashSet::new))));

        List<MatchGroupingPlayer> sideARows = sideRows(rows, TEAM_A);
        List<MatchGroupingPlayer> sideBRows = sideRows(rows, TEAM_B);
        // 侧别映射里的固定组成员一律视为“固定”，其余分组球员即为机动池补位。
        Set<Long> fixedIds = unionMembers(groupMembers, sides.get(TEAM_A));
        fixedIds.addAll(unionMembers(groupMembers, sides.get(TEAM_B)));

        List<FixedGroupFillPlanner.Member> poolRows = rows.stream()
                .filter(row -> !fixedIds.contains(row.getPlayerId()))
                .map(row -> fillMember(row.getPlayerId(), memberById, players))
                .toList();
        FixedGroupFillPlanner.Selection selection = FixedGroupFillPlanner.plan(
                seedMembers(sideARows, fixedIds, memberById, players),
                seedMembers(sideBRows, fixedIds, memberById, players),
                sideARows.size(), sideBRows.size(), new ArrayList<>(poolRows));
        Map<Long, Integer> teamByPlayer = rows.stream()
                .collect(Collectors.toMap(MatchGroupingPlayer::getPlayerId,
                        MatchGroupingPlayer::getTeam, (first, second) -> first));
        List<FixedGroupFillView> fills = selection.fills().stream()
                .map(fill -> {
                    Integer position = memberById.containsKey(fill.playerId())
                            ? memberById.get(fill.playerId()).position() : null;
                    int side = teamByPlayer.getOrDefault(fill.playerId(), fill.side());
                    return new FixedGroupFillView(
                            fill.playerId(),
                            playerName(fill.playerId(), players),
                            position,
                            position == null ? null : Position.labelOf(position),
                            side == TEAM_A ? "A" : "B",
                            fill.reason());
                })
                .toList();
        return new FixedGroupDetail(view, fills);
    }

    private static List<FixedGroupRefView> refViews(List<FixedGroupRef> refs) {
        return refs == null ? List.of()
                : refs.stream().map(ref -> new FixedGroupRefView(
                        ref.id(), ref.groupNo(), ref.name())).toList();
    }

    private static List<MatchGroupingPlayer> sideRows(List<MatchGroupingPlayer> rows, int side) {
        return rows.stream().filter(row -> row.getTeam() == side).toList();
    }

    private static Set<Long> unionMembers(Map<Long, Set<Long>> groupMembers,
                                          List<FixedGroupRef> refs) {
        Set<Long> members = new HashSet<>();
        if (refs != null) {
            refs.forEach(ref -> members.addAll(groupMembers.getOrDefault(ref.id(), Set.of())));
        }
        return members;
    }

    private static List<FixedGroupFillPlanner.Member> seedMembers(
            List<MatchGroupingPlayer> rows, Set<Long> groupMembers,
            Map<Long, FixedGroupCycleMember> memberById,
            Map<Long, PlayerSnapshot> players) {
        return rows.stream()
                .filter(row -> groupMembers.contains(row.getPlayerId()))
                .map(row -> fillMember(row.getPlayerId(), memberById, players))
                .toList();
    }

    private static FixedGroupFillPlanner.Member fillMember(
            Long playerId, Map<Long, FixedGroupCycleMember> memberById,
            Map<Long, PlayerSnapshot> players) {
        FixedGroupCycleMember member = memberById.get(playerId);
        if (member != null) {
            return toFillMember(member);
        }
        PlayerSnapshot player = players.get(playerId);
        return new FixedGroupFillPlanner.Member(playerId, Integer.MAX_VALUE,
                player == null ? -1 : player.position(),
                player == null ? null : player.secondaryPosition(),
                player == null ? null : player.thirdPosition());
    }

    private static String playerName(Long playerId, Map<Long, PlayerSnapshot> players) {
        PlayerSnapshot player = players.get(playerId);
        return player == null ? "球员#" + playerId : player.name();
    }

    private List<GroupingCandidate> loadCandidates(MatchSnapshot match) {
        List<ConfirmedRegistration> registrations =
                registrationReadPort.findConfirmedRoster(match.id());
        if (registrations.isEmpty()) {
            return List.of();
        }
        List<Long> playerIds = registrations.stream()
                .map(ConfirmedRegistration::playerId)
                .distinct()
                .toList();
        List<PlayerSnapshot> players = playerReadPort.findByIds(match.teamId(), playerIds);
        Map<Long, UserAccountSnapshot> accounts = userAccountReadPort.findByIds(
                players.stream().map(PlayerSnapshot::userId).distinct().toList());
        return GroupingCandidates.select(match.guestsIncluded(), registrations, players, accounts);
    }

    private Map<Long, PlayerSnapshot> loadPlayers(Long teamId, List<Long> playerIds) {
        if (playerIds.isEmpty()) {
            return Map.of();
        }
        return playerReadPort.findByIds(teamId, playerIds.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(PlayerSnapshot::id, Function.identity()));
    }

    private static GroupingTeamsView toTeamsView(List<MatchGroupingPlayer> rows,
                                                 Map<Long, PlayerSnapshot> players) {
        return new GroupingTeamsView(
                rows.stream().filter(row -> row.getTeam() == TEAM_A)
                        .sorted(Comparator.comparing(MatchGroupingPlayer::getPlayerId))
                        .map(row -> toPlayerView(row, players.get(row.getPlayerId())))
                        .toList(),
                rows.stream().filter(row -> row.getTeam() == TEAM_B)
                        .sorted(Comparator.comparing(MatchGroupingPlayer::getPlayerId))
                        .map(row -> toPlayerView(row, players.get(row.getPlayerId())))
                        .toList());
    }

    private static GroupedPlayerView toPlayerView(MatchGroupingPlayer row, PlayerSnapshot player) {
        return new GroupedPlayerView(
                row.getPlayerId(),
                player == null ? "球员#" + row.getPlayerId() : player.name(),
                player == null ? null : player.jersey(),
                player == null ? -1 : player.position(),
                row.getManualScore(),
                row.getAutoScore(),
                row.getFinalScore(),
                isCaptain(row));
    }

    private static List<GroupedPlayerView> teamView(List<AssignedPlayer> team) {
        return team.stream()
                .sorted(Comparator.comparing(player -> player.candidate().playerId()))
                .map(player -> new GroupedPlayerView(
                        player.candidate().playerId(),
                        player.candidate().name(),
                        player.candidate().jersey(),
                        player.candidate().position(),
                        player.score().manualScore(),
                        player.score().autoScore(),
                        player.score().finalScore(),
                        false))
                .toList();
    }

    private static List<AssignedPlayer> toAssigned(List<MatchGroupingPlayer> rows,
                                                   Map<Long, PlayerSnapshot> players) {
        return rows.stream().map(row -> {
            PlayerSnapshot player = players.get(row.getPlayerId());
            GroupingCandidate candidate = player == null
                    ? new GroupingCandidate(row.getPlayerId(), "球员#" + row.getPlayerId(),
                            null, -1, new BigDecimal("3.00"))
                    : new GroupingCandidate(player.id(), player.name(), player.jersey(),
                            player.position(),
                            player.skill() == null ? new BigDecimal("3.00") : player.skill(),
                            player.secondaryPosition(), player.thirdPosition());
            GroupingScore score = new GroupingScore(row.getPlayerId(), row.getManualScore(),
                    row.getAutoScore(),
                    row.getFinalScore() == null ? ZERO : row.getFinalScore());
            return new AssignedPlayer(candidate, score);
        }).toList();
    }

    private static GroupingTeamsView emptyTeams() {
        return new GroupingTeamsView(List.of(), List.of());
    }

    private static MatchGroupingPlayer toRow(Long groupingId, AssignedPlayer player, int team) {
        MatchGroupingPlayer row = new MatchGroupingPlayer();
        row.setGroupingId(groupingId);
        row.setPlayerId(player.candidate().playerId());
        row.setTeam(team);
        row.setIsCaptain(MatchGroupingPlayer.NOT_CAPTAIN);
        row.setManualScore(player.score().manualScore());
        row.setAutoScore(player.score().autoScore());
        row.setFinalScore(player.score().finalScore());
        row.setIsDeleted(0);
        return row;
    }

    private static BigDecimal sum(List<AssignedPlayer> team) {
        return team.stream()
                .map(player -> player.score().finalScore())
                .filter(Objects::nonNull)
                .reduce(ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private static List<Long> candidateIds(List<GroupingCandidate> candidates) {
        return candidates.stream().map(GroupingCandidate::playerId).distinct().sorted().toList();
    }

    private static boolean visible(MatchGrouping grouping) {
        return grouping != null && (grouping.getIsDeleted() == null || grouping.getIsDeleted() == 0);
    }

    private static void requireInternal(MatchSnapshot match) {
        if (!match.internalOrTraining()) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "仅队内赛/训练赛支持分组");
        }
    }

    private static Map<String, Object> auditSnapshot(MatchGrouping grouping,
                                                     List<MatchGroupingPlayer> rows) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("matchId", grouping.getMatchId());
        values.put("strategy", grouping.getStrategy());
        values.put("manualWeight", grouping.getManualWeight());
        values.put("autoWeight", grouping.getAutoWeight());
        values.put("rosterFingerprint", grouping.getRosterFingerprint());
        values.put("generatedAt", grouping.getGeneratedAt());
        values.put("savedAt", grouping.getSavedAt());
        values.put("players", rows.stream().map(row -> {
            Map<String, Object> player = new LinkedHashMap<>();
            player.put("playerId", row.getPlayerId());
            player.put("team", row.getTeam());
            player.put("captain", isCaptain(row));
            player.put("manualScore", row.getManualScore());
            player.put("autoScore", row.getAutoScore());
            player.put("finalScore", row.getFinalScore());
            return player;
        }).toList());
        return values;
    }

    private enum ReadAudience { PLAYER, ADMIN }

    private record ReadModel(
            GroupingTeamsView teams,
            BigDecimal diff,
            List<String> warnings,
            LocalDateTime savedAt,
            GroupingScoresView scores,
            String rosterFingerprint,
            LocalDateTime generatedAt,
            List<Long> ungroupedPlayerIds,
            GroupingRosterDiffView rosterDiff,
            Integer strategy,
            String strategyLabel,
            GroupingFixedGroupsView fixedGroups,
            List<FixedGroupFillView> fills) {
    }

    /** 生成并落库后的分组、指纹、成员行与均衡警告。 */
    private record GeneratedGrouping(MatchGrouping grouping, String fingerprint,
                                     List<MatchGroupingPlayer> rows, List<String> warnings) {
    }

    /** 策略 2 生成结果：球员级 A/B 与侧别固定组映射。 */
    private record FixedGroupSelection(GroupingAssignment assignment,
                                       Map<Integer, List<Long>> groupIdsBySide) {
    }

    /** 一侧的固定组编制人数（含缺席）与已确认成员。 */
    private record SideSeed(int total, List<FixedGroupFillPlanner.Member> members) {
    }

    private record FixedGroupDetail(GroupingFixedGroupsView fixedGroups,
                                    List<FixedGroupFillView> fills) {
    }

    /** 调整后的目标队长：A/B 各一位，null 表示该队无队长。 */
    private record Captains(Long teamA, Long teamB) {
    }

    /** DTO 已做 0/2 校验；这里兜底直接调用应用服务的非法输入。 */
    private static GroupingStrategy parseStrategy(Integer code) {
        try {
            return GroupingStrategy.fromCodeOrDefault(code);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "非法分组策略");
        }
    }

    private static BusinessException validate(String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, message);
    }
}
