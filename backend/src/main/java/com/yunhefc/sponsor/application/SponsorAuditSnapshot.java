package com.yunhefc.sponsor.application;

import com.yunhefc.sponsor.domain.Sponsor;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 赞助审计快照：创建、编辑、排序与删除共用同一字段集合与顺序。
 */
final class SponsorAuditSnapshot {

    private SponsorAuditSnapshot() {
    }

    static Map<String, Object> of(Sponsor sponsor) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", sponsor.getName());
        values.put("tier", sponsor.getTier() == null ? null : sponsor.getTier().code());
        values.put("logoObjectKey", sponsor.getLogoObjectKey());
        values.put("description", sponsor.getDescription());
        values.put("sortOrder", sponsor.getSortOrder());
        return values;
    }

    static Map<String, Object> deleted(Sponsor sponsor) {
        Map<String, Object> values = of(sponsor);
        values.put("deleted", true);
        return values;
    }
}
