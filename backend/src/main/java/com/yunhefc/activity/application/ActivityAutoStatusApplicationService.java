package com.yunhefc.activity.application;

import com.yunhefc.activity.domain.ActivityStatus;
import com.yunhefc.activity.domain.ActivityStatusMachine;
import com.yunhefc.activity.domain.TeamActivity;
import com.yunhefc.activity.infrastructure.ActivityAutoAdvanceRow;
import com.yunhefc.activity.infrastructure.ActivityImageRepository;
import com.yunhefc.activity.infrastructure.TeamActivityMapper;
import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.common.time.ShanghaiTime;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 活动状态自动流转：每日 0 点按报名截止与结束时间追平状态，跳过已结束与已取消。
 * 每次实际推进与审计 Outbox 在同一事务内提交。
 */
@Service
@RequiredArgsConstructor
public class ActivityAutoStatusApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ActivityAutoStatusApplicationService.class);
    private static final String AUDIT_ACTION = "ACTIVITY_AUTO_STATUS_CHANGE";
    private static final String AUDIT_TARGET_TYPE = "ACTIVITY";

    private final TeamActivityMapper teamActivityMapper;
    private final ActivityImageRepository imageRepository;
    private final AuditRecorder auditRecorder;
    private final TransactionTemplate transactionTemplate;

    /**
     * @return 本次实际推进的活动数；重复执行返回 0。
     */
    public int advance() {
        LocalDateTime now = ShanghaiTime.now();
        int advanced = 0;
        for (ActivityAutoAdvanceRow candidate : teamActivityMapper.selectAutoAdvanceCandidates(
                ActivityStatus.SIGNUP_OPEN.code(), ActivityStatus.SIGNUP_CLOSED.code())) {
            try {
                Integer changed = transactionTemplate.execute(
                        status -> advanceOne(candidate.getId(), candidate.getTeamId(), now));
                advanced += changed == null ? 0 : changed;
            } catch (RuntimeException ex) {
                // 单个活动失败不影响同一轮其他活动的推进；下一次执行按主键幂等重试。
                log.warn("Auto advance failed, activityId={}", candidate.getId(), ex);
            }
        }
        if (advanced > 0) {
            log.debug("Advanced activity statuses automatically, count={}", advanced);
        }
        return advanced;
    }

    private int advanceOne(Long activityId, Long teamId, LocalDateTime now) {
        // 候选在事务外读出，锁行后按最新数据重新判定，避免覆盖并发的手动修改。
        TeamActivity activity = teamActivityMapper.selectByIdForUpdate(activityId, teamId);
        if (activity == null) {
            return 0;
        }
        ActivityStatus target = ActivityStatusMachine.autoTarget(activity, now);
        if (target == activity.getStatus()) {
            return 0;
        }

        List<String> imageKeys = imageRepository.keys(activityId);
        Map<String, Object> before = ActivityAuditSnapshot.of(activity, imageKeys);
        int updated = teamActivityMapper.advanceStatus(activityId, teamId,
                activity.getStatus().code(), target.code(), activity.getVersion());
        if (updated == 0) {
            return 0;
        }
        // 审计 after 取落库后的行，避免快照与 advanceStatus 的 SET 列漂移。
        TeamActivity saved = teamActivityMapper.selectByIdForUpdate(activityId, teamId);
        if (saved == null) {
            throw new IllegalStateException("自动流转后活动不存在: " + activityId);
        }
        auditRecorder.record(teamId, null, AuditRecorder.SYSTEM_ACTOR_NAME, AUDIT_ACTION,
                AUDIT_TARGET_TYPE, activityId, before, ActivityAuditSnapshot.of(saved, imageKeys));
        return 1;
    }
}
