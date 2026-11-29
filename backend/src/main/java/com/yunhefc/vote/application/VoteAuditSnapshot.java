package com.yunhefc.vote.application;

import com.yunhefc.vote.domain.Vote;
import com.yunhefc.vote.domain.VoteOption;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 投票审计快照：创建、改文字、改截止、取消与删除共用同一字段集合与顺序。
 */
final class VoteAuditSnapshot {

    private VoteAuditSnapshot() {
    }

    static Map<String, Object> of(Vote vote, List<VoteOption> options) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("title", vote.getTitle());
        values.put("description", vote.getDescription());
        values.put("maxChoices", vote.getMaxChoices());
        values.put("deadlineAt", vote.getDeadlineAt());
        values.put("status", vote.getStatus() == null ? null : vote.getStatus().code());
        values.put("options", options.stream().map(VoteAuditSnapshot::option).toList());
        return values;
    }

    static Map<String, Object> deleted(Vote vote, List<VoteOption> options) {
        Map<String, Object> values = of(vote, options);
        values.put("deleted", true);
        return values;
    }

    private static Map<String, Object> option(VoteOption option) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("id", option.getId());
        values.put("label", option.getLabel());
        values.put("imageObjectKey", option.getImageObjectKey());
        values.put("sortNo", option.getSortNo());
        return values;
    }
}
