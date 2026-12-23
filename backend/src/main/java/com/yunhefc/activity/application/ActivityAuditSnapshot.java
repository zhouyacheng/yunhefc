package com.yunhefc.activity.application;

import com.yunhefc.activity.domain.TeamActivity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 活动审计快照：创建、编辑与状态变更共用同一字段集合与顺序。
 */
final class ActivityAuditSnapshot {

    private ActivityAuditSnapshot() {
    }

    static Map<String, Object> of(TeamActivity activity, List<String> locationImageKeys) {
        Map<String, Object> values = identity(activity);
        values.put("startAt", activity.getStartAt());
        values.put("endAt", activity.getEndAt());
        values.put("signupDeadline", activity.getSignupDeadline());
        values.put("capacity", activity.getCapacity());
        values.put("familyAllowed", activity.isFamilyAllowed());
        values.put("costPerPerson", activity.getCostPerPerson());
        values.put("location", activity.getLocation());
        values.put("locationImageKeys", locationImageKeys);
        values.put("description", activity.getDescription());
        values.put("cancelReason", activity.getCancelReason());
        return values;
    }

    static Map<String, Object> deleted(TeamActivity activity, List<String> locationImageKeys) {
        Map<String, Object> values = of(activity, locationImageKeys);
        values.put("deleted", true);
        return values;
    }

    /** 活动分享审计快照（P-249）：只保留活动身份字段，与创建/编辑共用同一提取口径。 */
    static Map<String, Object> share(TeamActivity activity) {
        return identity(activity);
    }

    private static Map<String, Object> identity(TeamActivity activity) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("title", activity.getTitle());
        values.put("type", activity.getType().code());
        values.put("status", activity.getStatus().code());
        return values;
    }
}
