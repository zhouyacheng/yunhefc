package com.yunhefc.vote.domain;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.yunhefc.common.enums.CodedEnum;

/**
 * 投票状态：生命周期只允许 0→1（截止到达）与 0→2（管理员取消），终态不可重开（P-174）。
 */
public enum VoteStatus implements CodedEnum {

    ONGOING(0),
    FINISHED(1),
    CANCELLED(2);

    @EnumValue
    private final int code;

    VoteStatus(int code) {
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

    public static VoteStatus of(int code) {
        for (VoteStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知投票状态: " + code);
    }
}
