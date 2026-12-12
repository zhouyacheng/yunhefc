package com.yunhefc.activity.application;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yunhefc.activity.domain.ActivitySignup;
import com.yunhefc.activity.domain.SignupStatus;
import com.yunhefc.activity.infrastructure.ActivitySignupMapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 活动报名写入：自助报名与管理端补录共用，保证同一球员的写入/复用语义只在一处维护。
 * 调用方负责活动维度锁、状态门禁、资格与容量校验。
 */
@Component
@RequiredArgsConstructor
class ActivitySignupWriter {

    private final ActivitySignupMapper activitySignupMapper;

    ActivitySignup insert(Long activityId, Long playerId, SignupFamily family, LocalDateTime now) {
        ActivitySignup signup = new ActivitySignup();
        signup.setActivityId(activityId);
        signup.setPlayerId(playerId);
        signup.setWithFamily(family.withFamily());
        signup.setFamilyNote(family.familyNote());
        signup.setStatus(SignupStatus.CONFIRMED);
        signup.setSignedUpAt(now);
        try {
            activitySignupMapper.insert(signup);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.ACTIVITY_SIGNUP_CONFLICT);
        }
        return signup;
    }

    /** 已取消报名复用原行，不保留历史行。 */
    ActivitySignup reactivate(ActivitySignup signup, SignupFamily family, LocalDateTime now) {
        activitySignupMapper.update(null, new LambdaUpdateWrapper<ActivitySignup>()
                .eq(ActivitySignup::getId, signup.getId())
                .set(ActivitySignup::getWithFamily, family.withFamily())
                .set(ActivitySignup::getFamilyNote, family.familyNote())
                .set(ActivitySignup::getStatus, SignupStatus.CONFIRMED)
                .set(ActivitySignup::getSignedUpAt, now)
                .set(ActivitySignup::getCancelledAt, null)
                .set(ActivitySignup::getCancelledBy, null));
        signup.setWithFamily(family.withFamily());
        signup.setFamilyNote(family.familyNote());
        signup.setStatus(SignupStatus.CONFIRMED);
        signup.setSignedUpAt(now);
        signup.setCancelledAt(null);
        signup.setCancelledBy(null);
        return signup;
    }

    /** 审计快照：新增、复用、移除共用同一字段口径。 */
    static Map<String, Object> snapshot(ActivitySignup signup) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("activityId", signup.getActivityId());
        snapshot.put("playerId", signup.getPlayerId());
        snapshot.put("status", signup.getStatus().code());
        snapshot.put("withFamily", Boolean.TRUE.equals(signup.getWithFamily()));
        snapshot.put("familyNote", signup.getFamilyNote());
        snapshot.put("signedUpAt", signup.getSignedUpAt());
        snapshot.put("cancelledAt", signup.getCancelledAt());
        snapshot.put("cancelledBy", signup.getCancelledBy());
        return snapshot;
    }

    /** 家属选项与备注；备注统一去空白，空串视为无备注。 */
    record SignupFamily(boolean withFamily, String familyNote) {

        static SignupFamily of(Boolean withFamily, String familyNote) {
            return new SignupFamily(Boolean.TRUE.equals(withFamily),
                    ActivityQueryParsing.normalize(familyNote));
        }
    }
}
