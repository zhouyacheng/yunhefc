package com.yunhefc.player.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.util.Map;

/**
 * 球衣号范围校验；正式球员号码唯一由数据库唯一约束承担。
 */
public final class JerseyNumber {

    public static final int MIN = 0;
    public static final int MAX = 65535;
    public static final String RANGE_MESSAGE = "号码必须为 " + MIN + "–" + MAX + " 的整数";

    private JerseyNumber() {
    }

    public static void validate(Integer jersey) {
        if (jersey != null && (jersey < MIN || jersey > MAX)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, RANGE_MESSAGE,
                    Map.of("details", Map.of("jersey", RANGE_MESSAGE)));
        }
    }
}
