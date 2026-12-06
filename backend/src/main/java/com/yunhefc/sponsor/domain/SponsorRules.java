package com.yunhefc.sponsor.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.util.Map;

/**
 * 赞助校验矩阵（04 §8.1 sponsor 行、05 §3.20）：全部规则由应用层强校验，不使用 CHECK。
 */
public final class SponsorRules {

    public static final int NAME_MAX = 50;
    public static final int DESCRIPTION_MAX = 500;
    public static final long LOGO_MAX_BYTES = 5_242_880L;
    public static final String DIRECTION_UP = "up";
    public static final String DIRECTION_DOWN = "down";

    private SponsorRules() {
    }

    public static String requireName(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.isEmpty()) {
            throw validationError("name", "赞助商名称不能为空");
        }
        if (normalized.length() > NAME_MAX) {
            throw validationError("name", "赞助商名称不能超过 " + NAME_MAX + " 字");
        }
        return normalized;
    }

    /** 简介去除首尾空白；空值以空字符串落库（P-136 口径）。 */
    public static String normalizeDescription(String value) {
        String normalized = value == null ? "" : value.strip();
        if (normalized.length() > DESCRIPTION_MAX) {
            throw validationError("description", "简介不能超过 " + DESCRIPTION_MAX + " 字");
        }
        return normalized;
    }

    public static SponsorTier requireTier(Integer tier) {
        if (tier == null || tier < 0 || tier > 2) {
            throw validationError("tier", "赞助等级仅支持 0-白金赞助、1-黄金赞助、2-特别支持");
        }
        return SponsorTier.of(tier);
    }

    public static String requireDirection(String direction) {
        if (!DIRECTION_UP.equals(direction) && !DIRECTION_DOWN.equals(direction)) {
            throw validationError("direction", "direction 仅支持 up/down");
        }
        return direction;
    }

    /** SPA-03/04 绑定的 Logo 对象键：必须为本用户经 SPA-06 上传的对象（布局判定复用 ImageStore）。 */
    public static void requireLogoObjectKey(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw validationError("logoObjectKey", "Logo 对象键不合法");
        }
    }

    public static BusinessException validationError(String field, String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.message(),
                Map.of("details", Map.of(field, message)));
    }
}
