package com.yunhefc.fixedgroup.domain;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.yunhefc.common.enums.CodedEnum;

/**
 * 季度固定小组周期状态：仅允许 0→1，公示即锁定、不可回退或重新公示（04 §2.4、P-191）。
 */
public enum FixedGroupCycleStatus implements CodedEnum {

    DRAFT(0),
    PUBLISHED(1);

    @EnumValue
    private final int code;

    FixedGroupCycleStatus(int code) {
        this.code = code;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String label() {
        return name();
    }

    public static FixedGroupCycleStatus of(int code) {
        for (FixedGroupCycleStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知固定小组周期状态: " + code);
    }
}
