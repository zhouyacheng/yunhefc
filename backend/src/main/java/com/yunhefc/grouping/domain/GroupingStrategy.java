package com.yunhefc.grouping.domain;

import com.yunhefc.common.enums.CodedEnum;

/**
 * 分组策略。
 *
 * <p>{@link #STAR_BALANCED} 为默认策略，按球员星级均衡；{@link #POSITION_BALANCED}
 * 以第一位置分桶、第二/第三位置补位，局部搜索位置差优先于总分差；
 * {@link #FIXED_GROUPS} 按季度固定小组选组并从机动池补位（P-191，GRP-03 策略 2 接线随实施票 05 落地）。
 */
public enum GroupingStrategy implements CodedEnum {

    STAR_BALANCED(0),
    POSITION_BALANCED(1),
    FIXED_GROUPS(2);

    private final int code;

    GroupingStrategy(int code) {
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

    public static GroupingStrategy fromCode(int code) {
        GroupingStrategy strategy = find(code);
        if (strategy == null) {
            throw new IllegalArgumentException("未知分组策略: " + code);
        }
        return strategy;
    }

    /**
     * 读取口径：历史行与缺省请求均按默认策略处理。
     */
    public static GroupingStrategy fromCodeOrDefault(Integer code) {
        return code == null ? STAR_BALANCED : fromCode(code);
    }

    /**
     * 读取历史行：null 或脏值一律回退默认策略，避免读路径 500。
     */
    public static GroupingStrategy fromStoredCode(Integer code) {
        if (code == null) {
            return STAR_BALANCED;
        }
        GroupingStrategy strategy = find(code);
        return strategy == null ? STAR_BALANCED : strategy;
    }

    private static GroupingStrategy find(int code) {
        for (GroupingStrategy strategy : values()) {
            if (strategy.code == code) {
                return strategy;
            }
        }
        return null;
    }
}
