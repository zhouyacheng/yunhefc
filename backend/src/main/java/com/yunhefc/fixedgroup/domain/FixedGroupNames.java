package com.yunhefc.fixedgroup.domain;

/**
 * 固定组名由组号派生：一组…八组（04 §5.42、P-191）。
 */
public final class FixedGroupNames {

    private static final String[] NAMES = {
            "", "一组", "二组", "三组", "四组", "五组", "六组", "七组", "八组"
    };

    private FixedGroupNames() {
    }

    public static String name(int groupNo) {
        if (groupNo < 1 || groupNo > FixedGroupRules.MAX_GROUPS) {
            throw new IllegalArgumentException("组号必须在 1–8: " + groupNo);
        }
        return NAMES[groupNo];
    }
}
