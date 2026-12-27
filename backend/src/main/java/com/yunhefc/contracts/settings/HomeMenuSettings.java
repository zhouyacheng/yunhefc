package com.yunhefc.contracts.settings;

import com.fasterxml.jackson.annotation.JsonValue;

import java.util.List;
import java.util.Map;

/**
 * 首页功能菜单显隐配置；键固定为 {@link #KEYS}，缺失时按全部展示（P-232）。
 */
public record HomeMenuSettings(@JsonValue Map<String, Boolean> values)
        implements BooleanVisibilitySettings {

    /** 菜单键（按 C01/MP06 首页入口顺序）；新增入口需同步前端键表、DTO 与页面渲染。 */
    public static final List<String> KEYS = List.of(
            "activities", "ledger", "posts", "sponsors", "votes", "dashboard", "leaderboards",
            "cooperation", "fixedGroups", "groupingRules");

    public static final HomeMenuSettings ALL_VISIBLE = allVisible();

    public HomeMenuSettings {
        values = BooleanVisibilitySettings.immutableCopy(values);
    }

    private static HomeMenuSettings allVisible() {
        return new HomeMenuSettings(BooleanVisibilitySettings.allVisible(KEYS));
    }
}
