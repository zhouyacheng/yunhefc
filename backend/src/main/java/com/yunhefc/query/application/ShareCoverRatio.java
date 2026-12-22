package com.yunhefc.query.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

import java.util.Map;

/**
 * 分享封面比例：5x4 用于转发给朋友（500×400），1x1 用于分享到朋友圈（500×500）。
 */
public enum ShareCoverRatio {

    FIVE_BY_FOUR("5x4", 500, 400),
    SQUARE("1x1", 500, 500);

    private final String code;
    private final int width;
    private final int height;

    ShareCoverRatio(String code, int width, int height) {
        this.code = code;
        this.width = width;
        this.height = height;
    }

    public String code() {
        return code;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /** 缺省（未传参数）按转发给朋友的 5:4 处理；空串或非法值返回 40001。 */
    public static ShareCoverRatio parse(String value) {
        if (value == null) {
            return FIVE_BY_FOUR;
        }
        for (ShareCoverRatio ratio : values()) {
            if (ratio.code.equals(value)) {
                return ratio;
            }
        }
        throw new BusinessException(ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.message(),
                Map.of("details", Map.of("ratio", "仅支持 5x4 或 1x1")));
    }
}
