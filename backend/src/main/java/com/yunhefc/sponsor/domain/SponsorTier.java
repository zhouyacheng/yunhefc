package com.yunhefc.sponsor.domain;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.yunhefc.common.enums.CodedEnum;

/**
 * 赞助等级：三级固定，按级分组、组内手动排序（04 §2.4、P-187）。
 */
public enum SponsorTier implements CodedEnum {

    PLATINUM(0),
    GOLD(1),
    SPECIAL_SUPPORT(2);

    @EnumValue
    private final int code;

    SponsorTier(int code) {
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

    public static SponsorTier of(int code) {
        for (SponsorTier tier : values()) {
            if (tier.code == code) {
                return tier;
            }
        }
        throw new IllegalArgumentException("未知赞助等级: " + code);
    }
}
