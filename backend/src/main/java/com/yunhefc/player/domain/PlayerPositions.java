package com.yunhefc.player.domain;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.contracts.player.Position;

/**
 * 第一/第二/第三位置的层级与互异校验。
 *
 * <p>规则：第二/第三位置可空；填写第三位置前必须填写第二位置；
 * 显式修改第一位置导致未提供的后续位置冲突时自动清空；显式提供的值冲突时拒绝。
 */
public final class PlayerPositions {

    private PlayerPositions() {
    }

    /** PATCH 中的位置字段：区分「字段缺省」与「显式提供（值可为 null）」。 */
    public record OptionalPosition(boolean provided, Position value) {

        public static OptionalPosition absent() {
            return new OptionalPosition(false, null);
        }

        public static OptionalPosition of(Position value) {
            return new OptionalPosition(true, value);
        }
    }

    public record Resolved(Position secondary, Position third) {
    }

    public static Resolved resolve(Position primary,
                                   OptionalPosition secondary,
                                   OptionalPosition third,
                                   Position currentSecondary,
                                   Position currentThird) {
        Position nextSecondary = secondary.provided() ? secondary.value() : currentSecondary;
        if (nextSecondary != null && nextSecondary == primary) {
            if (secondary.provided()) {
                throw invalid("第二位置不能与第一位置相同");
            }
            nextSecondary = null;
        }

        Position nextThird = third.provided() ? third.value() : currentThird;
        if (nextThird != null && nextSecondary == null) {
            if (third.provided()) {
                throw invalid("设置第三位置前请先设置第二位置");
            }
            nextThird = null;
        }
        if (nextThird != null) {
            if (nextThird == primary) {
                if (third.provided()) {
                    throw invalid("第三位置不能与第一位置相同");
                }
                nextThird = null;
            } else if (nextThird == nextSecondary) {
                if (third.provided() || secondary.provided()) {
                    throw invalid("第三位置不能与第二位置相同");
                }
            }
        }
        return new Resolved(nextSecondary, nextThird);
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, message);
    }
}
