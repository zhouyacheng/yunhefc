package com.yunhefc.vote.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 投票校验矩阵（04 §8.1 三行、05 §3.19）：全部规则由应用层强校验，不使用 CHECK。
 */
public final class VoteRules {

    public static final int TITLE_MAX = 64;
    public static final int DESCRIPTION_MAX = 500;
    public static final int LABEL_MAX = 64;
    public static final int OPTION_MIN = 2;
    public static final int OPTION_MAX = 10;
    /** VOT-01 scope：0-进行中、1-已结束（含已取消）、2-全部。 */
    public static final Set<Integer> SCOPES = Set.of(0, 1, 2);

    /** 对象键 vote/{creatorUserId}/{ULID}.{ext}（04 §5.38，ULID 大写 Crockford Base32）。 */
    private static final Pattern IMAGE_KEY_FORMAT =
            Pattern.compile("^vote/(\\d+)/[0-9A-HJKMNP-TV-Z]{26}\\.(jpg|png|webp)$");

    private VoteRules() {
    }

    public static String requireTitle(String value) {
        return requireLength(value, TITLE_MAX, "title", "标题");
    }

    /** 描述去除首尾空白；空值以空字符串落库（P-136 口径）。 */
    public static String normalizeDescription(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.length() > DESCRIPTION_MAX) {
            throw validationError("description", "描述不能超过 " + DESCRIPTION_MAX + " 字");
        }
        return normalized;
    }

    public static void requireOptionCount(int count) {
        if (count < OPTION_MIN || count > OPTION_MAX) {
            throw validationError("options", "选项数量须为 " + OPTION_MIN + "–" + OPTION_MAX + " 个");
        }
    }

    public static String requireOptionLabel(String value) {
        return requireLength(value, LABEL_MAX, "options", "选项文字");
    }

    public static int requireMaxChoices(Integer maxChoices, int optionCount) {
        if (maxChoices == null || maxChoices < 1 || maxChoices > optionCount) {
            throw validationError("maxChoices", "最多可选数须为 1–" + optionCount);
        }
        return maxChoices;
    }

    public static void requireDeadlineFuture(LocalDateTime deadlineAt, LocalDateTime now) {
        if (deadlineAt == null) {
            throw validationError("deadlineAt", "截止时间不能为空");
        }
        if (!deadlineAt.isAfter(now)) {
            throw validationError("deadlineAt", "截止时间必须晚于当前时间");
        }
    }

    /** 终态或已过 deadline 的写操作一律 40921（读侧按 deadline_at 兜底，05 §3.19）。 */
    public static void requireOpen(Vote vote, LocalDateTime now) {
        if (vote.getStatus() != VoteStatus.ONGOING || !vote.getDeadlineAt().isAfter(now)) {
            throw new BusinessException(ErrorCode.VOTE_ALREADY_CLOSED);
        }
    }

    /** closed 由 status 与 deadline_at 取反派生（05 §4）。 */
    public static boolean isClosed(Vote vote, LocalDateTime now) {
        return vote.getStatus() != VoteStatus.ONGOING || !vote.getDeadlineAt().isAfter(now);
    }

    public static List<Long> requireBallotOptionIds(List<Long> optionIds, int maxChoices,
                                                    Set<Long> ownedOptionIds) {
        if (optionIds == null || optionIds.isEmpty()) {
            throw validationError("optionIds", "至少选择 1 个选项");
        }
        if (optionIds.size() > maxChoices) {
            throw validationError("optionIds", "最多可选 " + maxChoices + " 项");
        }
        if (optionIds.stream().anyMatch(id -> id == null)) {
            throw validationError("optionIds", "选项 ID 不能为空");
        }
        Set<Long> distinct = new HashSet<>(optionIds);
        if (distinct.size() != optionIds.size()) {
            throw validationError("optionIds", "选项不能重复");
        }
        if (!ownedOptionIds.containsAll(distinct)) {
            throw validationError("optionIds", "选项不属于本投票");
        }
        return List.copyOf(distinct);
    }

    /** VOT-06/07 绑定的 imageObjectKey：必须为本用户经 VOT-12 上传的对象键格式。 */
    public static void requireImageObjectKey(String objectKey, Long creatorUserId) {
        var matcher = objectKey == null ? null : IMAGE_KEY_FORMAT.matcher(objectKey);
        if (matcher == null || !matcher.matches()
                || !String.valueOf(creatorUserId).equals(matcher.group(1))) {
            throw validationError("imageObjectKey", "选项图对象键不合法");
        }
    }

    public static void requireScope(Integer scope) {
        if (scope == null || !SCOPES.contains(scope)) {
            throw validationError("scope", "scope 仅支持 0-进行中、1-已结束、2-全部");
        }
    }

    /** 状态筛选允许省略；出现时必须是合法枚举 code。 */
    public static void requireStatusFilter(Integer status) {
        if (status == null) {
            return;
        }
        try {
            VoteStatus.of(status);
        } catch (IllegalArgumentException ex) {
            throw validationError("status", "投票状态不合法");
        }
    }

    private static String requireLength(String value, int max, String field, String label) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.isEmpty()) {
            throw validationError(field, label + "不能为空");
        }
        if (normalized.length() > max) {
            throw validationError(field, label + "不能超过 " + max + " 字");
        }
        return normalized;
    }

    public static BusinessException validationError(String field, String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.message(),
                Map.of("details", Map.of(field, message)));
    }
}
