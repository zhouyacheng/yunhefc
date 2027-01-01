package com.yunhefc.contracts.player;

import com.baomidou.mybatisplus.annotation.EnumValue;
import com.yunhefc.common.enums.CodedEnum;

public enum Position implements CodedEnum {

    GOALKEEPER(0),
    DEFENDER(1),
    MIDFIELDER(2),
    FORWARD(3);

    @EnumValue
    private final int code;

    Position(int code) {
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

    public static boolean exists(Integer code) {
        return code != null && ofOrNull(code) != null;
    }

    private static Position ofOrNull(int code) {
        for (Position position : values()) {
            if (position.code == code) {
                return position;
            }
        }
        return null;
    }

    public static Position of(int code) {
        Position position = ofOrNull(code);
        if (position == null) {
            throw new IllegalArgumentException("未知位置: " + code);
        }
        return position;
    }

    public static Integer codeOrNull(Position position) {
        return position == null ? null : position.code();
    }

    public static String labelOrNull(Position position) {
        return position == null ? null : position.label();
    }

    public static String labelOf(Integer code) {
        return code == null ? null : of(code).label();
    }
}
