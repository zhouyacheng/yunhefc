package com.yunhefc.query.application;

/**
 * 分享封面资源类型：比赛/活动；code 用于缓存键与日志定位。
 */
public enum ShareCoverKind {

    MATCH("match"),
    ACTIVITY("activity");

    private final String code;

    ShareCoverKind(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
