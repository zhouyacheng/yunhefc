package com.yunhefc.match.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.attendance.application.AttendanceApplicationService;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.auth.application.InviteService;
import com.yunhefc.content.application.ContentAlbumApplicationService;
import com.yunhefc.event.application.EventApplicationService;
import com.yunhefc.grouping.application.GroupingApplicationService;
import com.yunhefc.lineup.application.LineupApplicationService;
import com.yunhefc.registration.application.RegistrationLifecycleApplicationService;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.optimisticlock.VersionedWrite;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.util.DateRanges;
import com.yunhefc.contracts.event.DerivedScoreSnapshot;
import com.yunhefc.contracts.event.EventScoreReadPort;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.MatchCancelledEvent;
import com.yunhefc.contracts.messaging.MatchPostponedEvent;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.registration.RegistrationQueueCounts;
import com.yunhefc.contracts.registration.RegistrationReadPort;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.contracts.settings.MatchDeadlineSettingsPort;
import com.yunhefc.contracts.settings.RegistrationDefaults;
import com.yunhefc.contracts.settings.RegistrationDefaultsPort;
import com.yunhefc.infra.outbox.OutboxService;
import com.yunhefc.match.domain.MatchStatus;
import com.yunhefc.match.domain.MatchStatusMachine;
import com.yunhefc.match.domain.MatchTimeRules;
import com.yunhefc.match.domain.MatchType;
import com.yunhefc.match.domain.OurSide;
import com.yunhefc.match.domain.TeamMatch;
import com.yunhefc.match.dto.MatchDtos.MatchAdminQuery;
import com.yunhefc.match.dto.MatchDtos.MatchAdminView;
import com.yunhefc.match.dto.MatchDtos.MatchCancelRequest;
import com.yunhefc.match.dto.MatchDtos.MatchCreateRequest;
import com.yunhefc.match.dto.MatchDtos.MatchDeleteRequest;
import com.yunhefc.match.dto.MatchDtos.MatchDeletionResult;
import com.yunhefc.match.dto.MatchDtos.MatchScheduleRequest;
import com.yunhefc.match.dto.MatchDtos.MatchStatusRequest;
import com.yunhefc.match.dto.MatchDtos.MatchUpdateRequest;
import com.yunhefc.match.infrastructure.TeamMatchMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@Service
@RequiredArgsConstructor
public class MatchAdminApplicationService {

    private static final Logger log = LoggerFactory.getLogger(MatchAdminApplicationService.class);
    private static final int CREATE_ATTEMPTS = 20;
    private static final String DEFAULT_FORMAT = "8人制";
    private static final String MATCH_EDIT_PERMISSION = "match:edit:any";
    private static final String OUR_TEAM_MARKER = "云河FC";
    /** 定时任务没有登录用户；team_match.created_by 非空，0 表示系统创建。 */
    private static final long SYSTEM_CREATED_BY = 0L;
    private static final VersionedWrite<TeamMatch> MATCHES =
            VersionedWrite.of("比赛", TeamMatch::getVersion);

    private final TeamMatchMapper teamMatchMapper;
    private final EventScoreReadPort eventScoreReadPort;
    private final RegistrationDefaultsPort registrationDefaultsPort;
    private final MatchDeadlineSettingsPort matchDeadlineSettingsPort;
    private final RegistrationReadPort registrationReadPort;
    private final AuditRecorder auditRecorder;
    private final OutboxService outboxService;
    private final TransactionTemplate transactionTemplate;
    private final RegistrationLifecycleApplicationService registrationLifecycleService;
    private final AttendanceApplicationService attendanceApplicationService;
    private final EventApplicationService eventApplicationService;
    private final LineupApplicationService lineupApplicationService;
    private final GroupingApplicationService groupingApplicationService;
    private final InviteService inviteService;
    private final ContentAlbumApplicationService contentAlbumApplicationService;
    private final PlayerReadPort playerReadPort;

    public MatchAdminView create(MatchCreateRequest request) {
        AuthPrincipal actor = CurrentUser.principal();
        return createFor(actor.teamId(), request,
                new CreationActor(actor.userId(), actor.userId(), actor.name()));
    }

    /**
     * 定时任务创建：无登录上下文，创建人记 0（系统），审计操作人为「系统」。
     */
    public MatchAdminView createScheduled(Long teamId, MatchCreateRequest request) {
        return createFor(teamId, request,
                new CreationActor(SYSTEM_CREATED_BY, null, AuditRecorder.SYSTEM_ACTOR_NAME));
    }

    private MatchAdminView createFor(Long teamId, MatchCreateRequest request, CreationActor actor) {
        TeamMatch prepared = prepare(teamId, request, actor.createdBy());
        Integer requestedRound = request.round();
        for (int attempt = 1; attempt <= CREATE_ATTEMPTS; attempt++) {
            try {
                return transactionTemplate.execute(status -> persist(teamId, prepared, requestedRound,
                        actor.auditUserId(), actor.auditName()));
            } catch (DuplicateKeyException | DeadlockLoserDataAccessException
                     | CannotAcquireLockException ex) {
                if (attempt == CREATE_ATTEMPTS) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "场次编号冲突，请重试");
                }
                sleepBeforeRetry();
            }
        }
        throw new IllegalStateException("unreachable");
    }

    /** 创建人与审计操作人；定时任务以系统身份写入。 */
    private record CreationActor(long createdBy, Long auditUserId, String auditName) {
    }

    @Transactional(readOnly = true)
    public PageResponse<MatchAdminView> list(MatchAdminQuery query) {
        Long teamId = CurrentUser.principal().teamId();
        long page = query.page();
        long pageSize = query.pageSize();
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "分页参数不合法");
        }
        MatchStatus status = MatchQueryParsing.status(query.status());
        MatchType type = MatchQueryParsing.type(query.type());
        String season = MatchQueryParsing.seasonFilter(query.season());
        String scope = MatchQueryParsing.scope(query.scope());
        DateRanges.Range dateRange = DateRanges.parse(query.startDate(), query.endDate());
        MatchQueryParsing.AdminSort sort = MatchQueryParsing.adminSort(query.sort());

        LambdaQueryWrapper<TeamMatch> wrapper = new LambdaQueryWrapper<TeamMatch>()
                .eq(TeamMatch::getTeamId, teamId)
                .eq(status != null, TeamMatch::getStatus, status)
                .eq(type != null, TeamMatch::getType, type)
                .eq(season != null, TeamMatch::getSeason, season);
        if (dateRange != null) {
            wrapper.ge(TeamMatch::getStartAt, dateRange.startAt())
                    .lt(TeamMatch::getStartAt, dateRange.endExclusiveAt());
        }
        if (MatchQueryParsing.SCOPE_UPCOMING.equals(scope)) {
            // 与 MAT-02 同口径：状态未结束且未取消，且结束时间未过。
            wrapper.notIn(TeamMatch::getStatus, MatchStatus.FINISHED, MatchStatus.CANCELLED)
                    .gt(TeamMatch::getEndAt, ShanghaiTime.now());
        } else if (MatchQueryParsing.SCOPE_HISTORY.equals(scope)) {
            wrapper.in(TeamMatch::getStatus, MatchStatus.FINISHED, MatchStatus.CANCELLED);
        }
        switch (sort.field()) {
            case START_AT -> wrapper.orderBy(true, sort.ascending(), TeamMatch::getStartAt);
            case END_AT -> wrapper.orderBy(true, sort.ascending(), TeamMatch::getEndAt);
            case SEASON -> wrapper.orderBy(true, sort.ascending(), TeamMatch::getSeason);
            case TYPE -> wrapper.orderBy(true, sort.ascending(), TeamMatch::getType);
            case SEASON_MATCH_NO -> wrapper.orderBy(true, sort.ascending(), TeamMatch::getSeasonMatchNo);
        }
        wrapper.orderByAsc(TeamMatch::getId);

        Page<TeamMatch> result = teamMatchMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<Long> matchIds = result.getRecords().stream().map(TeamMatch::getId).toList();
        Map<Long, RegistrationQueueCounts> counts = registrationReadPort.queueCounts(matchIds);
        Map<Long, DerivedScoreSnapshot> derivedScores = eventScoreReadPort.findDerivedScores(matchIds);
        Map<Long, String> creatorNames = playerReadPort.findNamesByUserIds(teamId,
                result.getRecords().stream().map(TeamMatch::getCreatedBy).toList());
        List<MatchAdminView> items = result.getRecords().stream()
                .map(match -> toView(match,
                        counts.getOrDefault(match.getId(), RegistrationQueueCounts.EMPTY),
                        derivedScores.get(match.getId()),
                        creatorNames.get(match.getCreatedBy())))
                .toList();
        return PageResponse.of(items, result.getTotal(), page, pageSize);
    }

    @Transactional(readOnly = true)
    public List<String> seasons() {
        return teamMatchMapper.selectSeasons(CurrentUser.principal().teamId());
    }

    @Transactional(readOnly = true)
    public MatchAdminView detail(Long matchId) {
        Long teamId = CurrentUser.principal().teamId();
        TeamMatch match = teamMatchMapper.selectOne(new LambdaQueryWrapper<TeamMatch>()
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId));
        if (match == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "比赛不存在");
        }
        return toView(match, counts(matchId), derivedScore(matchId));
    }

    public MatchAdminView update(Long matchId, MatchUpdateRequest request) {
        rejectUnknownFields(request);
        for (int attempt = 1; attempt <= CREATE_ATTEMPTS; attempt++) {
            try {
                return transactionTemplate.execute(status -> updateOnce(matchId, request));
            } catch (DuplicateKeyException | DeadlockLoserDataAccessException
                     | CannotAcquireLockException ex) {
                if (attempt == CREATE_ATTEMPTS) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "场次编号冲突，请重试");
                }
                sleepBeforeRetry();
            }
        }
        throw new IllegalStateException("unreachable");
    }

    private MatchAdminView updateOnce(Long matchId, MatchUpdateRequest request) {
        Long teamId = CurrentUser.principal().teamId();
        // 行锁：与报名域名额锁串行化，并保证后续版本/容量判断读到最新已提交数据。
        TeamMatch match = MATCHES.locked(
                teamMatchMapper.selectByIdForUpdate(matchId, teamId), request.getVersion());

        Map<String, Object> before = MatchAuditSnapshot.of(match);
        applyChanges(teamId, match, request);

        int updated = teamMatchMapper.update(null,
                VersionedWrite.bumpVersion(TeamMatch::getVersion, request.getVersion())
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId)
                .set(TeamMatch::getTitle, match.getTitle())
                .set(TeamMatch::getStartAt, match.getStartAt())
                .set(TeamMatch::getEndAt, match.getEndAt())
                .set(TeamMatch::getSignupDeadline, match.getSignupDeadline())
                .set(TeamMatch::getCancelLock, match.getCancelLock())
                .set(TeamMatch::getVenue, match.getVenue())
                .set(TeamMatch::getCompetition, match.getCompetition())
                .set(TeamMatch::getSeason, match.getSeason())
                .set(TeamMatch::getSeasonMatchNo, match.getSeasonMatchNo())
                .set(TeamMatch::getRound, match.getRound())
                .set(TeamMatch::getHomeTeamName, match.getHomeTeamName())
                .set(TeamMatch::getAwayTeamName, match.getAwayTeamName())
                .set(TeamMatch::getCapacity, match.getCapacity())
                .set(TeamMatch::getGuestCapacity, match.getGuestCapacity())
                .set(TeamMatch::getWaitlistCapacity, match.getWaitlistCapacity())
                .set(TeamMatch::getIncludeGuests, match.getIncludeGuests()));
        TeamMatch saved = MATCHES.afterUpdate(updated,
                () -> teamMatchMapper.selectByIdForUpdate(matchId, teamId));
        auditRecorder.recordCurrent("MATCH_UPDATE", "MATCH", matchId, before, MatchAuditSnapshot.of(saved));
        return toView(saved, counts(matchId), derivedScore(matchId));
    }

    @Transactional
    public MatchAdminView changeStatus(Long matchId, MatchStatusRequest request) {
        return doChangeStatus(matchId, request);
    }

    private MatchAdminView doChangeStatus(Long matchId, MatchStatusRequest request) {
        MatchStatus target = MatchStatus.of(request.status());
        MatchStatusMachine.requireManualTarget(target);
        Long teamId = CurrentUser.principal().teamId();
        Long userId = CurrentUser.principal().userId();
        TeamMatch match = MATCHES.locked(
                teamMatchMapper.selectByIdForUpdate(matchId, teamId), request.version());

        Map<String, Object> before = MatchAuditSnapshot.of(match);
        // 未显式恢复自动流转时，手动修改默认停止自动流转。
        boolean manualStatus = request.manualStatus() == null || request.manualStatus();
        int updated = teamMatchMapper.update(null,
                VersionedWrite.bumpVersion(TeamMatch::getVersion, request.version())
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId)
                .set(TeamMatch::getStatus, target)
                .set(TeamMatch::getManualStatus, manualStatus)
                .set(TeamMatch::getStatusUpdatedAt, ShanghaiTime.now())
                .set(TeamMatch::getStatusUpdatedBy, userId));
        TeamMatch saved = MATCHES.afterUpdate(updated,
                () -> teamMatchMapper.selectByIdForUpdate(matchId, teamId));
        auditRecorder.recordCurrent("MATCH_STATUS_CHANGE", "MATCH", matchId, before, MatchAuditSnapshot.of(saved));
        return toView(saved, counts(matchId), derivedScore(matchId));
    }

    /**
     * C 端详情页状态入口（MAT-12）：普通状态同 MAT-06；延期/取消分别复用 MAT-07/MAT-08。
     */
    @Transactional
    public MatchAdminView changeStatusFromPublic(Long matchId, MatchStatusRequest request) {
        MatchStatus target = MatchStatus.of(request.status());
        if (target == MatchStatus.POSTPONED) {
            if (!CurrentUser.principal().permissions().contains(MATCH_EDIT_PERMISSION)) {
                throw new BusinessException(ErrorCode.FORBIDDEN);
            }
            Map<String, String> details = new LinkedHashMap<>();
            if (request.startAt() == null) {
                details.put("startAt", "不能为空");
            }
            if (request.endAt() == null) {
                details.put("endAt", "不能为空");
            }
            if (!details.isEmpty()) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "延期必须提供新开始/结束时间", Map.of("details", details));
            }
            return doPostpone(matchId,
                    new MatchScheduleRequest(request.startAt(), request.endAt(), request.version()));
        }
        if (target == MatchStatus.CANCELLED) {
            if (request.reason() == null || request.reason().isBlank()) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                        "取消必须填写原因", Map.of("details", Map.of("reason", "不能为空")));
            }
            return doCancel(matchId, new MatchCancelRequest(request.reason(), request.version()));
        }
        return doChangeStatus(matchId, request);
    }

    @Transactional
    public MatchAdminView postpone(Long matchId, MatchScheduleRequest request) {
        return doPostpone(matchId, request);
    }

    private MatchAdminView doPostpone(Long matchId, MatchScheduleRequest request) {
        Long teamId = CurrentUser.principal().teamId();
        TeamMatch match = lockForTransition(matchId, teamId, request.version(),
                MatchStatusMachine::requirePostponable);
        MatchTimeRules.Schedule schedule = MatchTimeRules.validateAndDerive(
                request.startAt(), request.endAt(), matchDeadlineSettingsPort.load(teamId));

        Map<String, Object> before = MatchAuditSnapshot.of(match);
        int updated = teamMatchMapper.update(null,
                VersionedWrite.bumpVersion(TeamMatch::getVersion, request.version())
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId)
                .notIn(TeamMatch::getStatus,
                        MatchStatus.FINISHED, MatchStatus.POSTPONED, MatchStatus.CANCELLED)
                .set(TeamMatch::getStartAt, schedule.startAt())
                .set(TeamMatch::getEndAt, schedule.endAt())
                .set(TeamMatch::getSignupDeadline, schedule.signupDeadline())
                .set(TeamMatch::getCancelLock, schedule.cancelLock())
                .set(TeamMatch::getStatus, MatchStatus.POSTPONED)
                .set(TeamMatch::getManualStatus, true)
                .set(TeamMatch::getStatusUpdatedAt, ShanghaiTime.now())
                .set(TeamMatch::getStatusUpdatedBy, CurrentUser.principal().userId()));
        TeamMatch saved = reloadAfterTransition(updated, matchId, teamId,
                current -> MatchStatusMachine.requirePostponable(current.getStatus()));
        auditRecorder.recordCurrent("MATCH_POSTPONE", "MATCH", matchId, before, MatchAuditSnapshot.of(saved));
        appendScheduleChangedEvent(saved, false);
        return toView(saved, counts(matchId), derivedScore(matchId));
    }

    @Transactional
    public MatchAdminView reschedule(Long matchId, MatchScheduleRequest request) {
        return doReschedule(matchId, request);
    }

    private MatchAdminView doReschedule(Long matchId, MatchScheduleRequest request) {
        Long teamId = CurrentUser.principal().teamId();
        TeamMatch match = lockForTransition(matchId, teamId, request.version(),
                MatchStatusMachine::requireReschedulable);
        MatchTimeRules.Schedule schedule = MatchTimeRules.validateAndDerive(
                request.startAt(), request.endAt(), matchDeadlineSettingsPort.load(teamId));

        Map<String, Object> before = MatchAuditSnapshot.of(match);
        int updated = teamMatchMapper.update(null,
                VersionedWrite.bumpVersion(TeamMatch::getVersion, request.version())
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId)
                .eq(TeamMatch::getStatus, MatchStatus.POSTPONED)
                .set(TeamMatch::getStartAt, schedule.startAt())
                .set(TeamMatch::getEndAt, schedule.endAt())
                .set(TeamMatch::getSignupDeadline, schedule.signupDeadline())
                .set(TeamMatch::getCancelLock, schedule.cancelLock())
                .set(TeamMatch::getStatus, MatchStatus.SIGNUP_OPEN)
                .set(TeamMatch::getManualStatus, false)
                .set(TeamMatch::getStatusUpdatedAt, ShanghaiTime.now())
                .set(TeamMatch::getStatusUpdatedBy, CurrentUser.principal().userId()));
        TeamMatch saved = reloadAfterTransition(updated, matchId, teamId,
                current -> MatchStatusMachine.requireReschedulable(current.getStatus()));
        auditRecorder.recordCurrent("MATCH_RESCHEDULE", "MATCH", matchId, before, MatchAuditSnapshot.of(saved));
        appendScheduleChangedEvent(saved, true);
        return toView(saved, counts(matchId), derivedScore(matchId));
    }

    @Transactional
    public MatchAdminView cancel(Long matchId, MatchCancelRequest request) {
        return doCancel(matchId, request);
    }

    private MatchAdminView doCancel(Long matchId, MatchCancelRequest request) {
        Long teamId = CurrentUser.principal().teamId();
        TeamMatch match = lockForTransition(matchId, teamId, request.version(),
                MatchStatusMachine::requireCancellable);

        Map<String, Object> before = MatchAuditSnapshot.of(match);
        int updated = teamMatchMapper.update(null,
                VersionedWrite.bumpVersion(TeamMatch::getVersion, request.version())
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId)
                .notIn(TeamMatch::getStatus, MatchStatus.FINISHED, MatchStatus.CANCELLED)
                .set(TeamMatch::getStatus, MatchStatus.CANCELLED)
                .set(TeamMatch::getManualStatus, true)
                .set(TeamMatch::getStatusUpdatedAt, ShanghaiTime.now())
                .set(TeamMatch::getStatusUpdatedBy, CurrentUser.principal().userId()));
        TeamMatch saved = reloadAfterTransition(updated, matchId, teamId,
                current -> MatchStatusMachine.requireCancellable(current.getStatus()));
        String reason = request.reason().strip();
        Map<String, Object> after = MatchAuditSnapshot.of(saved);
        after.put("reason", reason);
        auditRecorder.recordCurrent("MATCH_CANCEL", "MATCH", matchId, before, after);
        outboxService.append(saved.getTeamId(), "MATCH", matchId, EventTypes.MATCH_CANCELLED,
                new MatchCancelledEvent(matchId, saved.getTitle(), reason));
        return toView(saved, counts(matchId), derivedScore(matchId));
    }

    /**
     * MAT-15：任意状态伪删除，同事务级联清理下游数据；不发通知，写审计。
     */
    @Transactional
    public MatchDeletionResult delete(Long matchId, MatchDeleteRequest request) {
        Long teamId = CurrentUser.principal().teamId();
        TeamMatch match = MATCHES.locked(
                teamMatchMapper.selectByIdForUpdate(matchId, teamId), request.version());
        Map<String, Object> before = MatchAuditSnapshot.of(match);

        int updated = teamMatchMapper.update(null,
                VersionedWrite.bumpVersion(TeamMatch::getVersion, request.version())
                .eq(TeamMatch::getId, matchId)
                .eq(TeamMatch::getTeamId, teamId)
                .set(TeamMatch::getIsDeleted, 1));
        if (updated == 0) {
            throw MATCHES.conflict(match.getVersion());
        }

        registrationLifecycleService.deleteByLockedMatch(matchId);
        attendanceApplicationService.deleteByLockedMatch(matchId);
        eventApplicationService.deleteByLockedMatch(matchId);
        lineupApplicationService.deleteByLockedMatch(matchId);
        groupingApplicationService.deleteByLockedMatch(matchId);
        inviteService.revokeForMatch(teamId, matchId);
        contentAlbumApplicationService.detachMatch(teamId, matchId);

        auditRecorder.recordCurrent("MATCH_DELETE", "MATCH", matchId,
                before, MatchAuditSnapshot.deleted(match));
        log.info("match deleted, matchId={}, teamId={}, season={}, seasonMatchNo={}",
                matchId, teamId, match.getSeason(), match.getSeasonMatchNo());
        return new MatchDeletionResult(true);
    }

    /**
     * 延期与重新排期共用 MATCH_POSTPONED 事件，由 rescheduled 区分文案。
     */
    private void appendScheduleChangedEvent(TeamMatch match, boolean rescheduled) {
        outboxService.append(match.getTeamId(), "MATCH", match.getId(), EventTypes.MATCH_POSTPONED,
                new MatchPostponedEvent(match.getId(), match.getTitle(), match.getStartAt(), rescheduled));
    }

    private TeamMatch lockForTransition(Long matchId, Long teamId, Integer version,
                                        Consumer<MatchStatus> stateGuard) {
        return MATCHES.locked(teamMatchMapper.selectByIdForUpdate(matchId, teamId), version,
                match -> stateGuard.accept(match.getStatus()));
    }

    private TeamMatch reloadAfterTransition(int updated, Long matchId, Long teamId,
                                            Consumer<TeamMatch> stateGuard) {
        return MATCHES.afterUpdate(updated,
                () -> teamMatchMapper.selectByIdForUpdate(matchId, teamId), stateGuard);
    }

    private void rejectUnknownFields(MatchUpdateRequest request) {
        if (request.getUnknownFields().isEmpty()) {
            return;
        }
        Map<String, String> details = new LinkedHashMap<>();
        for (String field : request.getUnknownFields()) {
            details.put(field, "不可修改字段");
        }
        throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.message(), Map.of("details", details));
    }

    private void applyChanges(Long teamId, TeamMatch match, MatchUpdateRequest request) {
        if (request.getTitle() != null) {
            match.setTitle(requiredText(request.getTitle(), "title", "比赛名称"));
        }
        if (request.getVenue() != null) {
            match.setVenue(requiredText(request.getVenue(), "venue", "场地"));
        }
        if (request.getHomeTeamName() != null) {
            match.setHomeTeamName(requiredText(request.getHomeTeamName(), "homeTeamName", "主队名称"));
        }
        if (request.getAwayTeamName() != null) {
            match.setAwayTeamName(requiredText(request.getAwayTeamName(), "awayTeamName", "客队名称"));
        }
        if (request.hasCompetition()) {
            match.setCompetition(MatchQueryParsing.normalize(request.getCompetition()));
        }
        if (request.hasRound()) {
            match.setRound(request.getRound());
        }
        if (request.hasSeason()) {
            String season = seasonForUpdate(request.getSeason());
            if (!season.equals(match.getSeason())) {
                match.setSeason(season);
                match.setSeasonMatchNo((int) (teamMatchMapper.maxSeasonMatchNo(teamId, season) + 1));
            }
        }
        if (request.getIncludeGuests() != null) {
            match.setIncludeGuests(request.getIncludeGuests());
        }
        if (request.getWaitlistCapacity() != null) {
            match.setWaitlistCapacity(request.getWaitlistCapacity());
        }
        LocalDateTime nextStart = request.getStartAt() == null ? match.getStartAt() : request.getStartAt();
        LocalDateTime nextEnd = request.getEndAt() == null ? match.getEndAt() : request.getEndAt();
        boolean scheduleChanged = !nextStart.equals(match.getStartAt())
                || !nextEnd.equals(match.getEndAt());
        LocalDateTime signupDeadline = match.getSignupDeadline();
        LocalDateTime cancelLock = match.getCancelLock();
        if (scheduleChanged) {
            MatchTimeRules.Schedule schedule = MatchTimeRules.validateAndDerive(
                    nextStart, nextEnd, matchDeadlineSettingsPort.load(teamId));
            match.setStartAt(schedule.startAt());
            match.setEndAt(schedule.endAt());
            signupDeadline = schedule.signupDeadline();
            cancelLock = schedule.cancelLock();
        }
        if (request.getSignupDeadline() != null) {
            signupDeadline = request.getSignupDeadline();
        }
        if (request.getCancelLock() != null) {
            cancelLock = request.getCancelLock();
        }
        if (scheduleChanged || request.getSignupDeadline() != null || request.getCancelLock() != null) {
            MatchTimeRules.validateDeadlines(match.getStartAt(), signupDeadline, cancelLock);
            match.setSignupDeadline(signupDeadline);
            match.setCancelLock(cancelLock);
        }
        if (request.getCapacity() != null || request.getGuestCapacity() != null) {
            RegistrationQueueCounts counts = counts(match.getId());
            if (request.getCapacity() != null) {
                if (request.getCapacity() < counts.confirmedCount()) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "正式名额不得低于已确认正式人数");
                }
                match.setCapacity(request.getCapacity());
            }
            if (request.getGuestCapacity() != null) {
                if (request.getGuestCapacity() < counts.guestCount()) {
                    throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                            "外挂名额不得低于已确认外挂人数");
                }
                match.setGuestCapacity(request.getGuestCapacity());
            }
        }
    }

    private String seasonForUpdate(String requested) {
        String season = MatchQueryParsing.normalize(requested);
        if (season == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "赛季不能为空",
                    Map.of("details", Map.of("season", "赛季不能为空")));
        }
        try {
            return MatchQueryParsing.validSeason(season);
        } catch (BusinessException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "赛季必须为四位年份",
                    Map.of("details", Map.of("season", "赛季必须为四位年份")));
        }
    }

    private RegistrationQueueCounts counts(Long matchId) {
        return registrationReadPort.queueCounts(List.of(matchId))
                .getOrDefault(matchId, RegistrationQueueCounts.EMPTY);
    }

    private String requiredText(String value, String field, String label) {
        String normalized = MatchQueryParsing.normalize(value);
        if (normalized == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + "不能为空",
                    Map.of("details", Map.of(field, "不能为空")));
        }
        return normalized;
    }

    private void sleepBeforeRetry() {
        try {
            Thread.sleep(java.util.concurrent.ThreadLocalRandom.current().nextInt(5, 30));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "场次编号冲突，请重试");
        }
    }

    private TeamMatch prepare(Long teamId, MatchCreateRequest request, Long createdBy) {
        if (request.type() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "比赛类型不能为空");
        }
        MatchType type = MatchQueryParsing.type(request.type());
        String title = MatchQueryParsing.normalize(request.title());
        String homeTeamName = MatchQueryParsing.normalize(request.homeTeamName());
        String awayTeamName = MatchQueryParsing.normalize(request.awayTeamName());
        String venue = MatchQueryParsing.normalize(request.venue());
        String format = defaultWhenBlank(request.format(), DEFAULT_FORMAT);
        String competition = MatchQueryParsing.normalize(request.competition());
        String season = season(request.season());
        MatchTimeRules.Schedule schedule = MatchTimeRules.validateAndDerive(
                request.startAt(), request.endAt(), matchDeadlineSettingsPort.load(teamId));

        OurSide ourSide = ourSide(type, request.ourSide(), homeTeamName, awayTeamName);

        if ((request.scoreHome() == null) != (request.scoreAway() == null)) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "比分必须成对传入");
        }
        int scoreHome = request.scoreHome() == null ? 0 : request.scoreHome();
        int scoreAway = request.scoreAway() == null ? 0 : request.scoreAway();

        RegistrationDefaults defaults = null;
        if (request.capacity() == null || request.guestCapacity() == null
                || request.waitlistCapacity() == null) {
            defaults = registrationDefaultsPort.load(teamId);
        }
        int capacity = request.capacity() == null ? defaults.maxPlayers() : request.capacity();
        int guestCapacity = request.guestCapacity() == null ? defaults.maxGuests() : request.guestCapacity();
        int waitlistCapacity = request.waitlistCapacity() == null
                ? defaults.maxWaitlist() : request.waitlistCapacity();
        if (capacity < 1 || guestCapacity < 0 || waitlistCapacity < 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "名额配置不合法");
        }

        TeamMatch match = new TeamMatch();
        match.setTeamId(teamId);
        match.setTitle(title);
        match.setType(type);
        match.setFormat(format);
        match.setStartAt(schedule.startAt());
        match.setEndAt(schedule.endAt());
        match.setSignupDeadline(schedule.signupDeadline());
        match.setCancelLock(schedule.cancelLock());
        match.setVenue(venue);
        match.setCompetition(competition);
        match.setSeason(season);
        match.setRound(request.round());
        match.setHomeTeamName(homeTeamName);
        match.setAwayTeamName(awayTeamName);
        match.setOurSide(ourSide);
        match.setStatus(MatchStatus.SIGNUP_OPEN);
        match.setManualStatus(false);
        match.setCapacity(capacity);
        match.setGuestCapacity(guestCapacity);
        match.setWaitlistCapacity(waitlistCapacity);
        match.setIncludeGuests(request.includeGuests() == null || request.includeGuests());
        match.setScoreHome(scoreHome);
        match.setScoreAway(scoreAway);
        match.setVersion(0);
        match.setCreatedBy(createdBy);
        return match;
    }

    private MatchAdminView persist(Long teamId, TeamMatch match, Integer requestedRound,
                                   Long auditActorUserId, String auditActorName) {
        match.setId(null);
        int seasonMatchNo = (int) (teamMatchMapper.maxSeasonMatchNo(teamId, match.getSeason()) + 1);
        match.setSeasonMatchNo(seasonMatchNo);
        match.setRound(requestedRound == null ? seasonMatchNo : requestedRound);
        match.setTotalMatchNo((int) (teamMatchMapper.maxTotalMatchNo(teamId) + 1));
        teamMatchMapper.insert(match);
        TeamMatch saved = teamMatchMapper.selectById(match.getId());
        auditRecorder.record(teamId, auditActorUserId, auditActorName,
                "MATCH_CREATE", "MATCH", saved.getId(), null, MatchAuditSnapshot.of(saved));
        return toView(saved, RegistrationQueueCounts.EMPTY, null);
    }

    private OurSide ourSide(MatchType type, Integer requested, String homeTeamName, String awayTeamName) {
        if (type != MatchType.OFFICIAL && type != MatchType.FRIENDLY) {
            return null;
        }
        if (requested != null) {
            return OurSide.of(requested);
        }
        if (homeTeamName.contains(OUR_TEAM_MARKER)) {
            return OurSide.HOME;
        }
        if (awayTeamName.contains(OUR_TEAM_MARKER)) {
            return OurSide.AWAY;
        }
        throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION, "对外比赛必须确定我方主客");
    }

    private String season(String requested) {
        String season = MatchQueryParsing.normalize(requested);
        if (season == null) {
            return String.valueOf(LocalDate.now(ShanghaiTime.ZONE).getYear());
        }
        return MatchQueryParsing.validSeason(season);
    }

    private String defaultWhenBlank(String value, String fallback) {
        String normalized = MatchQueryParsing.normalize(value);
        return normalized == null ? fallback : normalized;
    }

    private DerivedScoreSnapshot derivedScore(Long matchId) {
        return eventScoreReadPort.findDerivedScore(matchId).orElse(null);
    }

    private MatchAdminView toView(TeamMatch match, RegistrationQueueCounts counts,
                                  DerivedScoreSnapshot derived) {
        return toView(match, counts, derived,
                playerReadPort.findNameByUserId(match.getTeamId(), match.getCreatedBy()).orElse(null));
    }

    private MatchAdminView toView(TeamMatch match, RegistrationQueueCounts counts,
                                  DerivedScoreSnapshot derived, String createdByName) {
        MatchSummaryMapping.ResolvedScore score = MatchSummaryMapping.resolveScore(match, derived);
        return new MatchAdminView(
                match.getId(),
                match.getTitle(),
                match.getType().code(),
                match.getType().label(),
                match.getFormat(),
                match.getStartAt(),
                match.getEndAt(),
                match.getSignupDeadline(),
                match.getCancelLock(),
                match.getVenue(),
                match.getCompetition(),
                match.getSeason(),
                match.getRound(),
                match.getHomeTeamName(),
                match.getAwayTeamName(),
                match.getOurSide() == null ? null : match.getOurSide().code(),
                match.getOurSide() == null ? null : match.getOurSide().label(),
                match.getStatus().code(),
                match.getStatus().label(),
                Boolean.TRUE.equals(match.getManualStatus()),
                match.getCapacity(),
                match.getGuestCapacity(),
                match.getWaitlistCapacity(),
                Boolean.TRUE.equals(match.getIncludeGuests()),
                score.scoreHome(),
                score.scoreAway(),
                match.getSeasonMatchNo(),
                match.getTotalMatchNo(),
                counts.confirmedCount(),
                counts.guestCount(),
                counts.waitlistCount(),
                match.getVersion(),
                match.getStatusUpdatedAt(),
                match.getStatusUpdatedBy(),
                match.getCreatedBy(),
                createdByName,
                match.getCreatedAt(),
                match.getUpdatedAt());
    }
}
