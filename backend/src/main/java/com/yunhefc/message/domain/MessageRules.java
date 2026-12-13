package com.yunhefc.message.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.util.Map;

/**
 * 公共消息校验矩阵（04 §8.1 message 行、05 §3.23）：全部规则由应用层强校验，不使用 CHECK。
 */
public final class MessageRules {

    public static final int TITLE_MAX = 128;
    public static final int CONTENT_MAX = 2000;
    public static final int KEYWORD_MAX = 100;
    public static final int PUBLIC_LIMIT = 10;

    private MessageRules() {
    }

    public static String requireTitle(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.isEmpty()) {
            throw validationError("title", "消息标题不能为空");
        }
        if (normalized.length() > TITLE_MAX) {
            throw validationError("title", "消息标题不能超过 " + TITLE_MAX + " 字");
        }
        return normalized;
    }

    public static String requireContent(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.isEmpty()) {
            throw validationError("content", "消息正文不能为空");
        }
        if (normalized.length() > CONTENT_MAX) {
            throw validationError("content", "消息正文不能超过 " + CONTENT_MAX + " 字");
        }
        return normalized;
    }

    /** 新建只允许草稿或已发布；已下架只能由已发布转入。 */
    public static MessageStatus requireCreateStatus(Integer value) {
        MessageStatus status = requireStatus(value);
        if (status == MessageStatus.OFFLINE) {
            throw validationError("status", "新建消息只能保存为草稿或直接发布");
        }
        return status;
    }

    public static MessageStatus requireStatus(Integer value) {
        if (value == null) {
            throw validationError("status", "消息状态不能为空");
        }
        try {
            return MessageStatus.of(value);
        } catch (IllegalArgumentException ex) {
            throw validationError("status", "消息状态仅支持 0-草稿、1-已发布、2-已下架");
        }
    }

    /** 重复发布幂等；下架仅允许已发布；回退草稿仅允许当前已是草稿。 */
    public static void requireTransition(MessageStatus current, MessageStatus target) {
        if (target == MessageStatus.PUBLISHED) {
            return;
        }
        if (target == MessageStatus.OFFLINE) {
            if (current != MessageStatus.PUBLISHED) {
                throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "只有已发布消息才能下架");
            }
            return;
        }
        if (current != MessageStatus.DRAFT) {
            throw new BusinessException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "已发布或已下架消息不能回退为草稿");
        }
    }

    public static String normalizeKeyword(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.length() > KEYWORD_MAX) {
            throw validationError("keyword", "搜索关键字不能超过 " + KEYWORD_MAX + " 字");
        }
        return normalized;
    }

    public static BusinessException validationError(String field, String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.message(),
                Map.of("details", Map.of(field, message)));
    }
}
