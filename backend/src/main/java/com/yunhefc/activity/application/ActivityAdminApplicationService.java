package com.yunhefc.activity.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yunhefc.activity.domain.ActivityRules;
import com.yunhefc.activity.domain.ActivitySignup;
import com.yunhefc.activity.domain.ActivityStatus;
import com.yunhefc.activity.domain.ActivityStatusMachine;
import com.yunhefc.activity.domain.ActivityType;
import com.yunhefc.activity.domain.SignupStatus;
import com.yunhefc.activity.domain.TeamActivity;
import com.yunhefc.activity.dto.ActivityDtos.ActivityAdmin;
import com.yunhefc.activity.dto.ActivityDtos.ActivityAdminQuery;
import com.yunhefc.activity.dto.ActivityDtos.ActivityCreateRequest;
import com.yunhefc.activity.dto.ActivityDtos.ActivityDeleteRequest;
import com.yunhefc.activity.dto.ActivityDtos.ActivityDeletionResult;
import com.yunhefc.activity.dto.ActivityDtos.ActivityImageUploadView;
import com.yunhefc.activity.dto.ActivityDtos.ActivitySignupCreateRequest;
import com.yunhefc.activity.dto.ActivityDtos.ActivitySignupRemoveResult;
import com.yunhefc.activity.dto.ActivityDtos.ActivitySignupResponse;
import com.yunhefc.activity.dto.ActivityDtos.ActivitySignupView;
import com.yunhefc.activity.dto.ActivityDtos.ActivityStatusRequest;
import com.yunhefc.activity.dto.ActivityDtos.ActivityUpdateRequest;
import com.yunhefc.activity.infrastructure.ActivityImageRepository;
import com.yunhefc.activity.infrastructure.ActivitySignupCountRow;
import com.yunhefc.activity.infrastructure.ActivitySignupMapper;
import com.yunhefc.activity.infrastructure.TeamActivityMapper;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.auth.application.InviteService;
import com.yunhefc.content.application.ContentAlbumApplicationService;
import com.yunhefc.common.api.PageResponse;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.optimisticlock.VersionedWrite;
import com.yunhefc.common.player.PlayerAccountEligibility;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.common.util.DateRanges;
import com.yunhefc.common.util.LikePattern;
import com.yunhefc.contracts.messaging.ActivityCancelledEvent;
import com.yunhefc.contracts.messaging.ActivityCreatedEvent;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.infra.outbox.OutboxService;
import com.yunhefc.infra.storage.ImagePolicy;
import com.yunhefc.infra.storage.ImageStore;
import com.yunhefc.infra.storage.ObjectRemoval;
import com.yunhefc.infra.storage.ImageUrlSigner;
import com.yunhefc.infra.storage.StoredImage;
import com.yunhefc.ledger.application.LedgerApplicationService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * B 端活动：创建、编辑、状态流转、名单与移除报名，以及 FIL-03 场地环境图片上传。
 */
@Service
@RequiredArgsConstructor
public class ActivityAdminApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ActivityAdminApplicationService.class);
    private static final ImagePolicy ACTIVITY_IMAGE_POLICY =
            new ImagePolicy("activity", 5_242_880L, "图片不能超过 5MB");
    private static final VersionedWrite<TeamActivity> ACTIVITIES =
            VersionedWrite.of("活动", TeamActivity::getVersion);

    private final TeamActivityMapper teamActivityMapper;
    private final ActivitySignupMapper activitySignupMapper;
    private final ActivityRosterAssembler rosterAssembler;
    private final PlayerAccountEligibility playerEligibility;
    private final ActivityImageRepository imageRepository;
    private final ActivitySignupLock signupLock;
    private final ActivitySignupWriter signupWriter;
    private final AuditRecorder auditRecorder;
    private final OutboxService outboxService;
    private final ImageUrlSigner imageUrlSigner;
    private final ImageStore imageStore;
    private final ObjectRemoval objectRemoval;
    private final LedgerApplicationService ledgerApplicationService;
    private final ContentAlbumApplicationService contentAlbumApplicationService;
    private final PlayerReadPort playerReadPort;
    private final InviteService inviteService;

    @Transactional(readOnly = true)
    public PageResponse<ActivityAdmin> list(ActivityAdminQuery query) {
        Long teamId = CurrentUser.principal().teamId();
        ActivityQueryParsing.validatePaging(query.page(), query.pageSize());
        String keyword = ActivityQueryParsing.keyword(query.keyword());
        DateRanges.Range dateRange = DateRanges.parse(query.startDate(), query.endDate());
        LambdaQueryWrapper<TeamActivity> wrapper = new LambdaQueryWrapper<TeamActivity>()
                .eq(TeamActivity::getTeamId, teamId)
                .eq(query.type() != null, TeamActivity::getType, ActivityQueryParsing.type(query.type()))
                .eq(query.status() != null, TeamActivity::getStatus, ActivityQueryParsing.status(query.status()));
        if (dateRange != null) {
            wrapper.ge(TeamActivity::getStartAt, dateRange.startAt())
                    .lt(TeamActivity::getStartAt, dateRange.endExclusiveAt());
        }
        wrapper.and(keyword != null, nested -> nested
                        .like(TeamActivity::getTitle, LikePattern.escape(keyword))
                        .or()
                        .like(TeamActivity::getLocation, LikePattern.escape(keyword)))
                .orderByDesc(TeamActivity::getStartAt)
                .orderByDesc(TeamActivity::getId);

        Page<TeamActivity> result = teamActivityMapper.selectPage(
                new Page<>(query.page(), query.pageSize()), wrapper);
        List<Long> activityIds = result.getRecords().stream().map(TeamActivity::getId).toList();
        Map<Long, Integer> counts = counts(activityIds);
        Map<Long, List<String>> images = imageRepository.keysByActivity(activityIds);
        Map<Long, String> creatorNames = playerReadPort.findNamesByUserIds(teamId,
                result.getRecords().stream().map(TeamActivity::getCreatedBy).toList());
        List<ActivityAdmin> items = result.getRecords().stream()
                .map(activity -> toAdmin(activity, counts.getOrDefault(activity.getId(), 0),
                        images.getOrDefault(activity.getId(), List.of()),
                        creatorNames.get(activity.getCreatedBy())))
                .toList();
        return PageResponse.of(items, result.getTotal(), query.page(), query.pageSize());
    }

    @Transactional(readOnly = true)
    public ActivityAdmin detail(Long activityId) {
        TeamActivity activity = requireActivity(CurrentUser.principal().teamId(), activityId);
        return toAdmin(activity, activitySignupMapper.countActive(activityId),
                imageRepository.keys(activityId));
    }

    @Transactional
    public ActivityAdmin create(ActivityCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        TeamActivity activity = new TeamActivity();
        activity.setTeamId(principal.teamId());
        activity.setTitle(requiredText(request.title(), "title", "活动名称"));
        activity.setType(requiredType(request.type()));
        activity.setStartAt(request.startAt());
        activity.setEndAt(request.endAt());
        activity.setSignupDeadline(request.signupDeadline());
        activity.setCapacity(request.capacity() == null
                ? ActivityRules.DEFAULT_CAPACITY : request.capacity());
        activity.setFamilyAllowed(Boolean.TRUE.equals(request.familyAllowed()));
        activity.setCostPerPerson(request.costPerPerson());
        activity.setLocation(requiredText(request.location(), "location", "活动地址"));
        activity.setDescription(optionalText(request.description()));
        ActivityRules.validateSchedule(activity.getStartAt(), activity.getEndAt(), activity.getSignupDeadline());
        ActivityRules.validateCapacity(activity.getCapacity());
        ActivityRules.validateCost(activity.getCostPerPerson());
        ActivityRules.validateImageKeys(request.locationImageKeys(),
                ActivityAdminApplicationService::issuedImageKey);
        activity.setStatus(ActivityStatus.SIGNUP_OPEN);
        activity.setVersion(0);
        activity.setCreatedBy(principal.userId());

        teamActivityMapper.insert(activity);
        imageRepository.replace(activity.getId(), request.locationImageKeys());
        auditRecorder.recordCurrent("ACTIVITY_CREATE", "ACTIVITY", activity.getId(),
                null, ActivityAuditSnapshot.of(activity, imageRepository.keys(activity.getId())));
        outboxService.append(activity.getTeamId(), "ACTIVITY", activity.getId(),
                EventTypes.ACTIVITY_CREATED,
                new ActivityCreatedEvent(activity.getId(), activity.getTitle(),
                        activity.getStartAt(), activity.getLocation()));
        log.info("activity created, activityId={}, teamId={}", activity.getId(), activity.getTeamId());
        return toAdmin(activity, 0, imageRepository.keys(activity.getId()));
    }

    @Transactional
    public ActivityAdmin update(Long activityId, ActivityUpdateRequest request) {
        rejectUnknownFields(request);
        Long teamId = CurrentUser.principal().teamId();
        TeamActivity activity = ACTIVITIES.locked(
                requireActivityForUpdate(teamId, activityId), request.getVersion());
        // 只有调低上限需要与报名「计数+写入」串行；调高不可能违反 count<=capacity。
        boolean capacityShrink = request.hasCapacity() && request.getCapacity() != null
                && (activity.getCapacity() == null
                || request.getCapacity() < activity.getCapacity());
        if (capacityShrink) {
            signupLock.acquire(activityId);
            int signupCount = activitySignupMapper.countActive(activityId);
            if (request.getCapacity() < signupCount) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "人数上限不得低于当前有效报名数");
            }
        }
        Map<String, Object> before = ActivityAuditSnapshot.of(activity, imageRepository.keys(activityId));
        applyChanges(activity, request);

        int updated = teamActivityMapper.update(null,
                VersionedWrite.bumpVersion(TeamActivity::getVersion, request.getVersion())
                .eq(TeamActivity::getId, activityId)
                .eq(TeamActivity::getTeamId, teamId)
                .set(TeamActivity::getTitle, activity.getTitle())
                .set(TeamActivity::getType, activity.getType())
                .set(TeamActivity::getStartAt, activity.getStartAt())
                .set(TeamActivity::getEndAt, activity.getEndAt())
                .set(TeamActivity::getSignupDeadline, activity.getSignupDeadline())
                .set(TeamActivity::getCapacity, activity.getCapacity())
                .set(TeamActivity::isFamilyAllowed, activity.isFamilyAllowed())
                .set(TeamActivity::getCostPerPerson, activity.getCostPerPerson())
                .set(TeamActivity::getLocation, activity.getLocation())
                .set(TeamActivity::getDescription, activity.getDescription()));
        TeamActivity saved = reloadAfterWrite(updated, teamId, activityId, null);
        if (request.hasLocationImageKeys()) {
            imageRepository.replace(activityId, request.getLocationImageKeys());
        }
        List<String> afterImages = imageRepository.keys(activityId);
        auditRecorder.recordCurrent("ACTIVITY_UPDATE", "ACTIVITY", activityId,
                before, ActivityAuditSnapshot.of(saved, afterImages));
        log.info("activity updated, activityId={}", activityId);
        return toAdmin(saved, activitySignupMapper.countActive(activityId), afterImages);
    }

    @Transactional
    public ActivityAdmin changeStatus(Long activityId, ActivityStatusRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        ActivityStatus target = ActivityStatus.of(request.status());
        String reason = target == ActivityStatus.CANCELLED
                ? optionalText(request.reason())
                : null;
        TeamActivity activity = ACTIVITIES.locked(
                requireActivityForUpdate(principal.teamId(), activityId), request.version(),
                current -> ActivityStatusMachine.requireTransition(current.getStatus(), target));
        // 取消与报名串行化：取消提交后不得再写入有效报名，避免漏发取消通知。
        if (target == ActivityStatus.CANCELLED) {
            signupLock.acquire(activityId);
        }
        List<String> imageKeys = imageRepository.keys(activityId);
        Map<String, Object> before = ActivityAuditSnapshot.of(activity, imageKeys);

        LambdaUpdateWrapper<TeamActivity> update =
                VersionedWrite.bumpVersion(TeamActivity::getVersion, request.version())
                .eq(TeamActivity::getId, activityId)
                .eq(TeamActivity::getTeamId, principal.teamId())
                .eq(TeamActivity::getStatus, activity.getStatus())
                .set(TeamActivity::getStatus, target);
        if (target == ActivityStatus.CANCELLED) {
            update.set(TeamActivity::getCancelReason, reason);
        }
        int updated = teamActivityMapper.update(null, update);
        TeamActivity saved = reloadAfterWrite(updated, principal.teamId(), activityId, target);
        auditRecorder.recordCurrent("ACTIVITY_STATUS_CHANGE", "ACTIVITY", activityId,
                before, ActivityAuditSnapshot.of(saved, imageKeys));
        if (target == ActivityStatus.CANCELLED) {
            outboxService.append(saved.getTeamId(), "ACTIVITY", activityId,
                    EventTypes.ACTIVITY_CANCELLED,
                    new ActivityCancelledEvent(activityId, saved.getTitle(), saved.getCancelReason()));
        }
        log.info("activity status changed, activityId={}, from={}, to={}",
                activityId, before.get("status"), target.code());
        return toAdmin(saved, activitySignupMapper.countActive(activityId), imageKeys);
    }

    /**
     * ACT-14：任意状态伪删除；同事务清理报名与图片，清空账本与相册关联，撤销有效活动邀请；不发通知，写审计。
     */
    @Transactional
    public ActivityDeletionResult delete(Long activityId, ActivityDeleteRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        TeamActivity activity = ACTIVITIES.locked(
                requireActivityForUpdate(principal.teamId(), activityId), request.version());
        signupLock.acquire(activityId);
        List<String> imageKeys = imageRepository.keys(activityId);
        Map<String, Object> before = ActivityAuditSnapshot.of(activity, imageKeys);

        int updated = teamActivityMapper.update(null,
                VersionedWrite.bumpVersion(TeamActivity::getVersion, request.version())
                .eq(TeamActivity::getId, activityId)
                .eq(TeamActivity::getTeamId, principal.teamId())
                .set(TeamActivity::getIsDeleted, 1));
        if (updated == 0) {
            throw ACTIVITIES.conflict(activity.getVersion());
        }

        activitySignupMapper.delete(new LambdaQueryWrapper<ActivitySignup>()
                .eq(ActivitySignup::getActivityId, activityId));
        imageRepository.deleteAll(activityId);
        objectRemoval.deleteAfterCommit(imageKeys);
        ledgerApplicationService.detachActivity(principal.teamId(), activityId);
        contentAlbumApplicationService.detachActivity(principal.teamId(), activityId);
        inviteService.revokeForActivity(principal.teamId(), activityId);

        auditRecorder.recordCurrent("ACTIVITY_DELETE", "ACTIVITY", activityId,
                before, ActivityAuditSnapshot.deleted(activity, imageKeys));
        log.info("activity deleted, activityId={}, teamId={}, images={}",
                activityId, principal.teamId(), imageKeys.size());
        return new ActivityDeletionResult(true);
    }

    @Transactional(readOnly = true)
    public PageResponse<ActivitySignupView> roster(Long activityId, long page, long pageSize) {
        Long teamId = CurrentUser.principal().teamId();
        requireActivity(teamId, activityId);
        return rosterAssembler.page(teamId, activityId, page, pageSize);
    }

    /**
     * 管理员移除与本人取消同一落库语义：更新原行 status=1，不伪删除；重复移除返回 false。
     */
    @Transactional
    public ActivitySignupRemoveResult removeSignup(Long activityId, Long signupId) {
        AuthPrincipal principal = CurrentUser.principal();
        TeamActivity activity = requireActivityForShare(principal.teamId(), activityId);
        ActivityStatusMachine.requireRemovableSignup(activity.getStatus());
        ActivitySignup signup = activitySignupMapper.selectOne(new LambdaQueryWrapper<ActivitySignup>()
                .eq(ActivitySignup::getId, signupId)
                .eq(ActivitySignup::getActivityId, activityId));
        if (signup == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "报名不存在");
        }
        if (signup.getStatus() == SignupStatus.CANCELLED) {
            return new ActivitySignupRemoveResult(false);
        }
        LocalDateTime now = ShanghaiTime.now();
        int updated = activitySignupMapper.update(null, new LambdaUpdateWrapper<ActivitySignup>()
                .eq(ActivitySignup::getId, signupId)
                .eq(ActivitySignup::getStatus, SignupStatus.CONFIRMED)
                .set(ActivitySignup::getStatus, SignupStatus.CANCELLED)
                .set(ActivitySignup::getCancelledAt, now)
                .set(ActivitySignup::getCancelledBy, principal.userId()));
        if (updated == 0) {
            return new ActivitySignupRemoveResult(false);
        }

        Map<String, Object> before = ActivitySignupWriter.snapshot(signup);
        signup.setStatus(SignupStatus.CANCELLED);
        signup.setCancelledAt(now);
        signup.setCancelledBy(principal.userId());
        Map<String, Object> after = ActivitySignupWriter.snapshot(signup);
        auditRecorder.recordCurrent("ACTIVITY_SIGNUP_REMOVE", "ACTIVITY_SIGNUP", signupId, before, after);
        log.info("activity signup removed, activityId={}, signupId={}, playerId={}",
                activityId, signupId, signup.getPlayerId());
        return new ActivitySignupRemoveResult(true);
    }

    /**
     * ACT-15：管理员为本队正式球员补录报名。与自助报名共用活动维度锁与计数，
     * 仅 0/1 状态可写；受人数上限约束；已取消报名复用原行；不发通知，写审计。
     */
    @Transactional
    public ActivitySignupResponse addSignup(Long activityId, ActivitySignupCreateRequest request) {
        AuthPrincipal principal = CurrentUser.principal();
        signupLock.acquire(activityId);
        TeamActivity activity = requireActivity(principal.teamId(), activityId);
        ActivityStatusMachine.requireAddableSignup(activity.getStatus());
        PlayerSnapshot player = playerEligibility.requireFormalActivePlayer(
                principal.teamId(), request.playerId());
        ActivitySignup existing = activitySignupMapper.selectOne(new LambdaQueryWrapper<ActivitySignup>()
                .eq(ActivitySignup::getActivityId, activityId)
                .eq(ActivitySignup::getPlayerId, player.id())
                .last("LIMIT 1"));
        ActivityRules.requireNotAlreadySignedUp(existing);
        boolean withFamily = Boolean.TRUE.equals(request.withFamily());
        ActivityRules.validateFamilyAllowed(activity, withFamily);
        int signupCount = activitySignupMapper.countActive(activityId);
        ActivityRules.requireCapacityAvailable(activity, signupCount);
        Map<String, Object> before = existing == null ? null : ActivitySignupWriter.snapshot(existing);
        LocalDateTime now = ShanghaiTime.now();
        ActivitySignupWriter.SignupFamily family =
                ActivitySignupWriter.SignupFamily.of(request.withFamily(), request.familyNote());
        ActivitySignup signup = existing == null
                ? signupWriter.insert(activityId, player.id(), family, now)
                : signupWriter.reactivate(existing, family, now);
        auditRecorder.recordCurrent("ACTIVITY_SIGNUP_ADD", "ACTIVITY_SIGNUP", signup.getId(),
                before, ActivitySignupWriter.snapshot(signup));
        log.info("activity signup added by admin, activityId={}, signupId={}, playerId={}",
                activityId, signup.getId(), player.id());
        return new ActivitySignupResponse(rosterAssembler.toView(signup, player));
    }

    public ActivityImageUploadView uploadImage(MultipartFile file) {
        AuthPrincipal principal = CurrentUser.principal();
        StoredImage stored = imageStore.store(file, ACTIVITY_IMAGE_POLICY, principal.userId());
        return new ActivityImageUploadView(stored.objectKey(), stored.signedUrl());
    }

    /** FIL-03 生成的对象键：activity/{uploaderUserId}/{ULID}.{ext}；布局判定在 ImageStore，不校验 owner。 */
    private static boolean issuedImageKey(String objectKey) {
        return ImageStore.issuedUnder(objectKey, ACTIVITY_IMAGE_POLICY);
    }

    private void applyChanges(TeamActivity activity, ActivityUpdateRequest request) {
        if (request.getTitle() != null) {
            activity.setTitle(requiredText(request.getTitle(), "title", "活动名称"));
        }
        if (request.getType() != null) {
            activity.setType(requiredType(request.getType()));
        }
        if (request.getStartAt() != null) {
            activity.setStartAt(request.getStartAt());
        }
        if (request.hasEndAt()) {
            activity.setEndAt(request.getEndAt());
        }
        if (request.getSignupDeadline() != null) {
            activity.setSignupDeadline(request.getSignupDeadline());
        }
        if (request.hasCapacity()) {
            activity.setCapacity(request.getCapacity());
        }
        if (request.hasFamilyAllowed()) {
            activity.setFamilyAllowed(Boolean.TRUE.equals(request.getFamilyAllowed()));
        }
        if (request.hasCostPerPerson()) {
            activity.setCostPerPerson(request.getCostPerPerson());
        }
        if (request.getLocation() != null) {
            activity.setLocation(requiredText(request.getLocation(), "location", "活动地址"));
        }
        if (request.hasLocationImageKeys()) {
            ActivityRules.validateImageKeysPresent(request.getLocationImageKeys(),
                    ActivityAdminApplicationService::issuedImageKey);
        }
        if (request.hasDescription()) {
            activity.setDescription(optionalText(request.getDescription()));
        }
        ActivityRules.validateSchedule(activity.getStartAt(), activity.getEndAt(), activity.getSignupDeadline());
        ActivityRules.validateCapacity(activity.getCapacity());
        ActivityRules.validateCost(activity.getCostPerPerson());
    }

    /**
     * 写入失败后重新读取：状态流转非法返回 40917，否则按版本冲突 40901。
     * 字段编辑不受状态限制（P-113），失败只可能是版本冲突。
     */
    private TeamActivity reloadAfterWrite(int updated, Long teamId, Long activityId,
                                          ActivityStatus target) {
        Supplier<TeamActivity> reload =
                () -> teamActivityMapper.selectByIdForUpdate(activityId, teamId);
        if (target == null) {
            return ACTIVITIES.afterUpdate(updated, reload);
        }
        return ACTIVITIES.afterUpdate(updated, reload,
                current -> ActivityStatusMachine.requireTransition(current.getStatus(), target));
    }

    private TeamActivity requireActivity(Long teamId, Long activityId) {
        TeamActivity activity = teamActivityMapper.selectOne(new LambdaQueryWrapper<TeamActivity>()
                .eq(TeamActivity::getId, activityId)
                .eq(TeamActivity::getTeamId, teamId));
        if (activity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        return activity;
    }

    private TeamActivity requireActivityForUpdate(Long teamId, Long activityId) {
        TeamActivity activity = teamActivityMapper.selectByIdForUpdate(activityId, teamId);
        if (activity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        return activity;
    }

    private TeamActivity requireActivityForShare(Long teamId, Long activityId) {
        TeamActivity activity = teamActivityMapper.selectByIdForShare(activityId, teamId);
        if (activity == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "活动不存在");
        }
        return activity;
    }

    private Map<Long, Integer> counts(List<Long> activityIds) {
        if (activityIds.isEmpty()) {
            return Map.of();
        }
        return activitySignupMapper.selectActiveCounts(activityIds).stream()
                .collect(Collectors.toMap(ActivitySignupCountRow::getActivityId,
                        ActivitySignupCountRow::getSignupCount));
    }

    private ActivityAdmin toAdmin(TeamActivity activity, int signupCount, List<String> imageKeys) {
        return toAdmin(activity, signupCount, imageKeys,
                playerReadPort.findNameByUserId(activity.getTeamId(), activity.getCreatedBy()).orElse(null));
    }

    private ActivityAdmin toAdmin(TeamActivity activity, int signupCount, List<String> imageKeys,
                                  String createdByName) {
        return new ActivityAdmin(
                activity.getId(),
                activity.getTitle(),
                activity.getType().code(),
                activity.getType().label(),
                activity.getStartAt(),
                activity.getEndAt(),
                activity.getSignupDeadline(),
                activity.getCapacity(),
                activity.isFamilyAllowed(),
                activity.getCostPerPerson(),
                activity.getLocation(),
                imageKeys,
                imageUrlSigner.signAllLongLived(imageKeys),
                activity.getDescription(),
                activity.getStatus().code(),
                activity.getStatus().label(),
                signupCount,
                ActivityRules.signupOpen(activity, signupCount, ShanghaiTime.now()),
                activity.getVersion(),
                activity.getCreatedBy(),
                createdByName);
    }

    private void rejectUnknownFields(ActivityUpdateRequest request) {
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

    private ActivityType requiredType(Integer code) {
        try {
            return ActivityType.of(code);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "活动类型不合法");
        }
    }

    private String requiredText(String value, String field, String label) {
        String normalized = ActivityQueryParsing.normalize(value);
        if (normalized == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, label + "不能为空",
                    Map.of("details", Map.of(field, "不能为空")));
        }
        return normalized;
    }

    private String optionalText(String value) {
        return ActivityQueryParsing.normalize(value);
    }
}
