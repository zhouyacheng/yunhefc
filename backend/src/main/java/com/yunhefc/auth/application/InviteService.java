package com.yunhefc.auth.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.auth.domain.AppRole;
import com.yunhefc.auth.domain.AppUser;
import com.yunhefc.auth.domain.InviteLink;
import com.yunhefc.auth.domain.InviteStatus;
import com.yunhefc.auth.domain.InviteType;
import com.yunhefc.auth.domain.RoleCodes;
import com.yunhefc.auth.domain.Team;
import com.yunhefc.auth.domain.UserStatus;
import com.yunhefc.auth.dto.AuthDtos.InviteCreateRequest;
import com.yunhefc.auth.dto.AuthDtos.InviteCreatedView;
import com.yunhefc.auth.dto.AuthDtos.InviteActivitySummary;
import com.yunhefc.auth.dto.AuthDtos.InviteTokenCreatedView;
import com.yunhefc.auth.dto.AuthDtos.InviteView;
import com.yunhefc.auth.dto.AuthDtos.InviteMatchSummary;
import com.yunhefc.auth.dto.AuthDtos.TeamView;
import com.yunhefc.auth.dto.AuthDtos.UserSummary;
import com.yunhefc.auth.infrastructure.AppRoleMapper;
import com.yunhefc.auth.infrastructure.AppUserMapper;
import com.yunhefc.auth.infrastructure.InviteLinkMapper;
import com.yunhefc.auth.infrastructure.InviteUseMapper;
import com.yunhefc.auth.infrastructure.TeamMapper;
import com.yunhefc.auth.infrastructure.UserRoleMapper;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.config.AppProperties;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.security.Hashing;
import com.yunhefc.contracts.activity.ActivityInviteReadPort;
import com.yunhefc.contracts.activity.ActivityInviteSnapshot;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.registration.MatchRosterPort;
import com.yunhefc.player.application.PlayerProfileApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InviteService {

    private final InviteLinkMapper inviteLinkMapper;
    private final InviteUseMapper inviteUseMapper;
    private final AppUserMapper userMapper;
    private final AppRoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final TeamMapper teamMapper;
    private final PlayerReadPort playerReadPort;
    private final PlayerProfileApplicationService playerProfileService;
    private final MatchReadPort matchReadPort;
    private final ActivityInviteReadPort activityInviteReadPort;
    private final AuditRecorder auditRecorder;
    private final MatchRosterPort matchRosterPort;
    private final UserViewAssembler userViewAssembler;
    private final AppProperties appProperties;

    public InviteLink findUsableForRegistration(String rawToken) {
        InviteLink invite = findByToken(rawToken);
        if (!isUsable(invite) || invite.getType().isActivity()) {
            throw new BusinessException(ErrorCode.INVITE_UNAVAILABLE);
        }
        return invite;
    }

    /**
     * 必须在事务内调用：FOR UPDATE 的锁随事务结束释放，事务外调用无法阻止并发撤销。
     */
    public InviteLink findUsableForAccept(String rawToken, Long userId) {
        InviteLink invite = findByTokenForUpdate(rawToken);
        if (invite == null || invite.getStatus() != InviteStatus.ACTIVE
                || invite.getExpiresAt().isBefore(ShanghaiTime.now())) {
            throw new BusinessException(ErrorCode.INVITE_UNAVAILABLE);
        }
        boolean exhausted = invite.getMaxUses() != null && invite.getUsedCount() >= invite.getMaxUses();
        if (exhausted && inviteUseMapper.countUse(invite.getId(), userId) == 0) {
            throw new BusinessException(ErrorCode.INVITE_UNAVAILABLE);
        }
        return invite;
    }

    public InviteView resolve(String rawToken) {
        InviteLink invite = findByToken(rawToken);
        if (invite == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "邀请不存在");
        }
        return toView(invite);
    }

    @Transactional
    public void consume(InviteLink invite, Long userId) {
        if (inviteUseMapper.insertIgnore(invite.getId(), userId) == 0) {
            return;
        }
        // 条件更新同时校验状态、过期与次数，避免已撤销/过期邀请在并发接受时被消费
        if (inviteLinkMapper.incrementUsedCount(invite.getId(), ShanghaiTime.now()) == 0) {
            throw new BusinessException(ErrorCode.INVITE_UNAVAILABLE);
        }
    }

    @Transactional
    public InviteView accept(String rawToken, Long userId) {
        InviteLink invite = findUsableForAccept(rawToken, userId);
        if (invite.getType().isActivity()) {
            throw new BusinessException(ErrorCode.INVITE_UNAVAILABLE, "活动邀请无需接受");
        }
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        PlayerSnapshot player = playerReadPort.findByUserId(userId).orElse(null);
        if (player == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "球员档案不存在");
        }

        if (invite.getType() == InviteType.MATCH) {
            consume(invite, userId);
            InviteView view = toView(invite);
            auditRecorder.recordCurrent("INVITE_ACCEPT", "INVITE", invite.getId(), null, view);
            return view;
        }

        if (player.type() == PlayerType.PLAYER.code()) {
            return toView(invite);
        }

        userMapper.updateStatus(userId, UserStatus.ACTIVE.code());
        playerProfileService.promoteToFormal(userId);
        AppRole guestRole = role(invite.getTeamId(), RoleCodes.GUEST);
        if (guestRole != null) {
            userRoleMapper.remove(userId, guestRole.getId());
        }
        AppRole playerRole = role(invite.getTeamId(), RoleCodes.PLAYER);
        if (playerRole == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "PLAYER 角色未初始化");
        }
        userRoleMapper.upsert(userId, playerRole.getId());
        consume(invite, userId);
        InviteView view = toView(invite);
        auditRecorder.recordCurrent("INVITE_ACCEPT", "INVITE", invite.getId(),
                java.util.Map.of("status", 0), java.util.Map.of("status", 1, "playerType", 1));
        return view;
    }

    @Transactional
    public InviteCreatedView create(Long inviterUserId, InviteCreateRequest request) {
        InviteType type = parseType(request.type());
        if (type.isActivity()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "活动邀请仅支持通过分享创建");
        }
        if (type == InviteType.MATCH && request.matchId() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "比赛邀请必须指定比赛");
        }
        if (type == InviteType.TEAM && request.matchId() != null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "入队邀请不能指定比赛");
        }
        Long teamId = teamId();
        if (type == InviteType.MATCH && matchReadPort.findById(request.matchId()).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "比赛不存在");
        }
        CreatedInvite created = createInternal(teamId, type, request.matchId(), null, inviterUserId,
                request.expiresInDays(), request.maxUses());
        auditCreate(created.invite());
        return new InviteCreatedView(inviteUrl(created.rawToken()), created.invite().getExpiresAt());
    }

    @Transactional
    public InviteTokenCreatedView createMatchInvite(Long inviterUserId, Long matchId, Integer expiresInDays,
                                                    Integer maxUses) {
        MatchSnapshot match = matchReadPort.findById(matchId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "比赛不存在"));
        ensureCanCreateMatchInvite(inviterUserId, matchId);
        CreatedInvite created = createInternal(match.teamId(), InviteType.MATCH, matchId, null,
                inviterUserId, expiresInDays, maxUses);
        auditCreate(created.invite());
        return new InviteTokenCreatedView(inviteUrl(created.rawToken()), created.rawToken(),
                created.invite().getExpiresAt());
    }

    /**
     * INV-07：分享活动创建带有效期的活动邀请；仅 ACTIVE 登录用户可创建，不设使用次数。
     */
    @Transactional
    public InviteTokenCreatedView createActivityInvite(Long inviterUserId, Long teamId, Long activityId,
                                                       Integer expiresInDays) {
        requireActiveAccount(inviterUserId);
        ActivityInviteSnapshot activity = activityInviteReadPort.findForInvite(teamId, activityId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "活动不存在"));
        CreatedInvite created = createInternal(teamId, InviteType.ACTIVITY, null, activity.id(),
                inviterUserId, expiresInDays, null);
        auditCreate(created.invite());
        return new InviteTokenCreatedView(inviteUrl(created.rawToken()), created.rawToken(),
                created.invite().getExpiresAt());
    }

    /**
     * ACT-14 活动删除级联：撤销该活动所有仍有效的活动邀请；不逐条写审计，由活动删除审计留痕。
     */
    @Transactional
    public void revokeForActivity(Long teamId, Long activityId) {
        inviteLinkMapper.revokeActiveForActivity(teamId, activityId, ShanghaiTime.now());
    }

    private void requireActiveAccount(Long userId) {
        AppUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (user.getStatus() == UserStatus.PENDING) {
            throw new BusinessException(ErrorCode.ACCOUNT_PENDING);
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
    }

    private void auditCreate(InviteLink invite) {
        auditRecorder.recordCurrent("INVITE_CREATE", "INVITE", invite.getId(), null,
                java.util.Map.of("type", invite.getType().code(), "expiresAt", invite.getExpiresAt(),
                        "maxUses", invite.getMaxUses() == null ? "" : invite.getMaxUses()));
    }

    private void ensureCanCreateMatchInvite(Long inviterUserId, Long matchId) {
        if (CurrentUser.principal().permissions().contains("invite:manage:any")) {
            return;
        }
        if (!matchRosterPort.isActiveFormalPlayer(matchId, inviterUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "仅本场正式球员或管理员可创建比赛邀请");
        }
    }

    public PageResponse<InviteView> list(Integer type, Integer status, long page, long pageSize) {
        Integer typeCode = type == null ? null : parseType(type).code();
        Integer statusCode = status == null ? null : parseStatus(status).code();
        Page<InviteLink> result = inviteLinkMapper.selectPage(new Page<>(page, pageSize),
                new LambdaQueryWrapper<InviteLink>()
                        .eq(typeCode != null, InviteLink::getType, typeCode)
                        .eq(statusCode != null, InviteLink::getStatus, statusCode)
                        .orderByDesc(InviteLink::getId));
        List<InviteLink> records = result.getRecords();
        Team team = records.isEmpty() ? null : teamMapper.selectById(records.get(0).getTeamId());
        Map<Long, UserSummary> inviters = inviterSummaries(records);
        Map<Long, MatchSnapshot> matches = matchSummaries(records);
        Map<Long, ActivityInviteSnapshot> activities = activitySummaries(records);
        return PageResponse.of(records.stream()
                        .map(invite -> toViewFromBatch(invite, team, matches, inviters, activities))
                        .toList(),
                result.getTotal(), page, pageSize);
    }

    private Map<Long, MatchSnapshot> matchSummaries(List<InviteLink> invites) {
        List<Long> matchIds = invites.stream()
                .map(InviteLink::getMatchId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (matchIds.isEmpty()) {
            return Map.of();
        }
        return matchReadPort.findByIds(matchIds).stream()
                .collect(Collectors.toMap(MatchSnapshot::id, Function.identity()));
    }

    private Map<Long, ActivityInviteSnapshot> activitySummaries(List<InviteLink> invites) {
        Map<Long, List<Long>> idsByTeam = invites.stream()
                .filter(invite -> invite.getActivityId() != null)
                .collect(Collectors.groupingBy(InviteLink::getTeamId,
                        Collectors.mapping(InviteLink::getActivityId, Collectors.toList())));
        Map<Long, ActivityInviteSnapshot> summaries = new HashMap<>();
        idsByTeam.forEach((teamId, activityIds) ->
                summaries.putAll(activityInviteReadPort.findActiveForDisplay(teamId, activityIds)));
        return summaries;
    }

    private Map<Long, UserSummary> inviterSummaries(List<InviteLink> invites) {
        List<Long> userIds = invites.stream().map(InviteLink::getInviterUserId).distinct().toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userViewAssembler.toSummaries(userMapper.selectBatchIds(userIds));
    }

    @Transactional
    public void revoke(Long id) {
        // 锁定邀请行，保证审计快照准确，并避免覆盖并发接受写入的 used_count
        InviteLink invite = inviteLinkMapper.findByIdForUpdate(id);
        if (invite == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (invite.getStatus() == InviteStatus.REVOKED) {
            return;
        }
        inviteLinkMapper.revoke(id, ShanghaiTime.now());
        auditRecorder.recordCurrent("INVITE_REVOKE", "INVITE", id,
                java.util.Map.of("status", invite.getStatus().code()),
                java.util.Map.of("status", InviteStatus.REVOKED.code()));
    }

    /**
     * P-182 比赛删除级联：撤销该比赛所有仍有效的比赛邀请；不逐条写审计，由比赛删除审计留痕。
     */
    @Transactional
    public void revokeForMatch(Long teamId, Long matchId) {
        inviteLinkMapper.revokeActiveForMatch(teamId, matchId, ShanghaiTime.now());
    }

    private CreatedInvite createInternal(Long teamId, InviteType type, Long matchId, Long activityId,
                                         Long inviterUserId, Integer expiresInDays, Integer maxUses) {
        int days = expiresInDays == null ? 7 : expiresInDays;
        if (days < 1 || days > 30) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "有效期必须为 1–30 天");
        }
        if (maxUses != null && maxUses < 1) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "使用次数上限必须大于 0");
        }
        String rawToken = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = ShanghaiTime.now();
        InviteLink invite = new InviteLink();
        invite.setTeamId(teamId);
        invite.setType(type);
        invite.setTokenHash(Hashing.sha256(rawToken));
        invite.setMatchId(matchId);
        invite.setActivityId(activityId);
        invite.setInviterUserId(inviterUserId);
        invite.setExpiresAt(now.plusSeconds(days * 24L * 3600));
        invite.setMaxUses(maxUses);
        invite.setUsedCount(0);
        invite.setStatus(InviteStatus.ACTIVE);
        invite.setCreatedAt(now);
        invite.setUpdatedAt(now);
        inviteLinkMapper.insert(invite);
        return new CreatedInvite(invite, rawToken);
    }

    private String inviteUrl(String rawToken) {
        return appProperties.getPublicBaseUrl() + "/invite/" + rawToken;
    }

    private InviteLink findByToken(String rawToken) {
        return inviteLinkMapper.findByTokenHash(requireTokenHash(rawToken));
    }

    private InviteLink findByTokenForUpdate(String rawToken) {
        return inviteLinkMapper.findByTokenHashForUpdate(requireTokenHash(rawToken));
    }

    private String requireTokenHash(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "邀请不存在");
        }
        return Hashing.sha256(rawToken);
    }

    private boolean isUsable(InviteLink invite) {
        if (invite == null || invite.getStatus() != InviteStatus.ACTIVE
                || invite.getExpiresAt().isBefore(ShanghaiTime.now())) {
            return false;
        }
        return invite.getMaxUses() == null || invite.getUsedCount() < invite.getMaxUses();
    }

    private InviteView toView(InviteLink invite) {
        Team team = teamMapper.selectById(invite.getTeamId());
        MatchSnapshot match = invite.getMatchId() == null ? null
                : matchReadPort.findById(invite.getMatchId()).orElse(null);
        ActivityInviteSnapshot activity = invite.getActivityId() == null ? null
                : activityInviteReadPort.findForDisplay(invite.getTeamId(),
                        List.of(invite.getActivityId())).get(invite.getActivityId());
        AppUser inviterUser = userMapper.selectById(invite.getInviterUserId());
        UserSummary inviter = inviterUser == null ? null : userViewAssembler.toSummary(inviterUser);
        return buildView(invite, team, match, activity, inviter);
    }

    /** 管理端列表：球队、比赛、邀请人与活动摘要均来自批量查询，缺失记录视为不存在。 */
    private InviteView toViewFromBatch(InviteLink invite, Team team,
                                       Map<Long, MatchSnapshot> matches,
                                       Map<Long, UserSummary> inviters,
                                       Map<Long, ActivityInviteSnapshot> activities) {
        MatchSnapshot match = invite.getMatchId() == null ? null : matches.get(invite.getMatchId());
        ActivityInviteSnapshot activity = invite.getActivityId() == null ? null
                : activities.get(invite.getActivityId());
        return buildView(invite, team, match, activity, inviters.get(invite.getInviterUserId()));
    }

    private InviteView buildView(InviteLink invite, Team team, MatchSnapshot match,
                                 ActivityInviteSnapshot activity, UserSummary inviter) {
        InviteStatus effectiveStatus = invite.getStatus();
        if (effectiveStatus == InviteStatus.ACTIVE && invite.getExpiresAt().isBefore(ShanghaiTime.now())) {
            effectiveStatus = InviteStatus.EXPIRED;
        }
        boolean exhausted = invite.getMaxUses() != null && invite.getUsedCount() >= invite.getMaxUses();
        Integer remaining = invite.getMaxUses() == null ? null : Math.max(0, invite.getMaxUses() - invite.getUsedCount());
        return new InviteView(
                invite.getId(),
                invite.getType().code(),
                invite.getType().label(),
                team == null ? null : new TeamView(team.getId(), team.getName(), team.getShortName()),
                invite.getMatchId(),
                match == null ? null
                        : new InviteMatchSummary(match.id(), match.title(), match.season(),
                        match.seasonMatchNo(), match.totalMatchNo(), match.startAt(),
                        match.endAt(), match.venue(), match.status(), match.homeTeamName(),
                        match.awayTeamName()),
                invite.getActivityId(),
                activity == null ? null : InviteActivitySummary.from(activity),
                inviter,
                invite.getExpiresAt(),
                invite.getMaxUses(),
                invite.getUsedCount(),
                remaining,
                effectiveStatus.code(),
                effectiveStatus.label(),
                exhausted,
                invite.getCreatedAt());
    }

    private record CreatedInvite(InviteLink invite, String rawToken) {
    }

    private InviteType parseType(int code) {
        try {
            return InviteType.of(code);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "邀请类型不合法");
        }
    }

    private InviteStatus parseStatus(int code) {
        try {
            return InviteStatus.of(code);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "邀请状态不合法");
        }
    }

    private AppRole role(Long teamId, String code) {
        return roleMapper.selectOne(new LambdaQueryWrapper<AppRole>()
                .eq(AppRole::getTeamId, teamId)
                .eq(AppRole::getCode, code));
    }

    private Long teamId() {
        Team team = teamMapper.selectOne(new LambdaQueryWrapper<Team>().orderByAsc(Team::getId).last("LIMIT 1"));
        if (team == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "球队未初始化");
        }
        return team.getId();
    }

}
