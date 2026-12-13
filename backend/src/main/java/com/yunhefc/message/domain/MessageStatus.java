package com.yunhefc.message.domain;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.yunhefc.common.enums.CodedEnum;

/**
 * 公共消息状态：草稿 → 已发布 → 已下架；已下架可重新发布（P-224）。
 */
public enum MessageStatus implements CodedEnum {

    DRAFT(0),
    PUBLISHED(1),
    OFFLINE(2);

    @EnumValue
    private final int code;

    MessageStatus(int code) {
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

    public static MessageStatus of(int code) {
        for (MessageStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知公共消息状态: " + code);
    }
}
