package com.yunhefc.common.security;

/**
 * 统计域权限码（05 §5.1）：维护历史排行榜导入数据；statsimports 分区准入。
 */
public final class StatsPermissions {

    public static final String MANAGE_ANY = "stats:manage:any";

    private StatsPermissions() {
    }
}
