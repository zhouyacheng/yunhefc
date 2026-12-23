package com.yunhefc.contracts.settings;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import com.yunhefc.common.enums.CodedEnum;

/**
 * 自动建赛可选的比赛类型；与 match.domain.MatchType 编码一致，仅开放不需要我方主客的内部类型。
 */
public enum AutoCreateMatchType implements CodedEnum {

    INTERNAL(1),
    TRAINING(2);

    private final int code;

    AutoCreateMatchType(int code) {
        this.code = code;
    }

    @JsonValue
    @Override
    public int code() {
        return code;
    }

    @Override
    public String label() {
        return name();
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static AutoCreateMatchType of(int code) {
        for (AutoCreateMatchType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        throw new IllegalArgumentException("未知自动建赛类型: " + code);
    }
}
