package com.yunhefc.activity.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 活动字段与报名门禁规则；数据库禁用 CHECK，全部由应用层强校验（04 §8.1）。
 */
public final class ActivityRules {

    public static final int MAX_IMAGES = 10;

    private ActivityRules() {
    }

    public static void validateSchedule(LocalDateTime startAt, LocalDateTime endAt,
                                        LocalDateTime signupDeadline) {
        if (endAt != null && !endAt.isAfter(startAt)) {
            throw invalid("endAt", "结束时间必须晚于开始时间");
        }
        if (signupDeadline.isAfter(startAt)) {
            throw invalid("signupDeadline", "报名截止不能晚于开始时间");
        }
    }

    /** 人数上限必填；创建未传时由应用服务补默认值 50（P-121）。 */
    public static final int DEFAULT_CAPACITY = 50;

    public static void validateCapacity(Integer capacity) {
        if (capacity == null) {
            throw invalid("capacity", "人数上限不能为空");
        }
        if (capacity < 1) {
            throw invalid("capacity", "人数上限至少为 1");
        }
        if (capacity > 65535) {
            throw invalid("capacity", "人数上限不能超过 65535");
        }
    }

    public static void validateCost(BigDecimal cost) {
        if (cost == null) {
            return;
        }
        if (cost.signum() < 0) {
            throw invalid("costPerPerson", "人均消费不能为负数");
        }
        if (cost.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw invalid("costPerPerson", "人均消费金额过大");
        }
        if (cost.stripTrailingZeros().scale() > 2) {
            throw invalid("costPerPerson", "人均消费最多两位小数");
        }
    }

    /** 编辑时显式出现的图片数组不得为 null；缺省保留、空数组清空。 */
    public static void validateImageKeysPresent(List<String> imageKeys, Predicate<String> issued) {
        if (imageKeys == null) {
            throw invalid("locationImageKeys", "场地环境图片不能为 null");
        }
        validateImageKeys(imageKeys, issued);
    }

    /** 0–10 张、顺序即展示顺序、不可重复；对象键格式经 issued 判定（布局 implementation 在 ImageStore）。 */
    public static void validateImageKeys(List<String> imageKeys, Predicate<String> issued) {
        if (imageKeys == null) {
            return;
        }
        if (imageKeys.size() > MAX_IMAGES) {
            throw invalid("locationImageKeys", "场地环境图片最多 " + MAX_IMAGES + " 张");
        }
        Set<String> seen = new HashSet<>();
        for (String objectKey : imageKeys) {
            if (objectKey == null || !issued.test(objectKey)) {
                throw invalid("locationImageKeys", "图片对象键不合法");
            }
            if (!seen.add(objectKey)) {
                throw invalid("locationImageKeys", "场地环境图片不能重复");
            }
        }
    }

    /** 活动级家属开关只约束新报名；关闭时拒绝携带家属，不回溯已有报名。 */
    public static void validateFamilyAllowed(TeamActivity activity, boolean withFamily) {
        if (withFamily && !activity.isFamilyAllowed()) {
            throw invalid("withFamily", "该活动不允许携带家属");
        }
    }

    /** 已确认报名不可重复提交；已取消报名由写入方复用原行。 */
    public static void requireNotAlreadySignedUp(ActivitySignup existing) {
        if (existing != null && existing.getStatus() == SignupStatus.CONFIRMED) {
            throw new BusinessException(ErrorCode.ACTIVITY_SIGNUP_CONFLICT);
        }
    }

    /** 有效报名数不得达到人数上限；家属不占名额。 */
    public static void requireCapacityAvailable(TeamActivity activity, int signupCount) {
        if (signupCount >= activity.getCapacity()) {
            throw new BusinessException(ErrorCode.ACTIVITY_FULL);
        }
    }

    /** 报名硬门禁：报名中、未过截止且未满员。 */
    public static boolean signupOpen(TeamActivity activity, int signupCount, LocalDateTime now) {
        return withinSignupWindow(activity, now)
                && signupCount < activity.getCapacity();
    }

    public static boolean withinSignupWindow(TeamActivity activity, LocalDateTime now) {
        return activity.getStatus() == ActivityStatus.SIGNUP_OPEN
                && now.isBefore(activity.getSignupDeadline());
    }

    private static BusinessException invalid(String field, String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.message(), Map.of("details", Map.of(field, message)));
    }
}
