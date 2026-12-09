package com.yunhefc.common.security;

import java.util.Set;

/**
 * 区分 C 端个人权限与 B 端后台权限。
 * 除自助资料、报名、签到、个人事件、比赛邀请、内容发布与 C 端只读看板外，其余权限均需进入后台使用。
 * 外挂（GUEST 角色）不满足后台准入，即使持有查看类后台权限码（P-196）。
 */
public final class BackendPermissions {

    /** 外挂角色：即使持有后台权限码也不具备后台准入（P-196）。 */
    private static final String GUEST_ROLE = "GUEST";

    private static final Set<String> C_ONLY = Set.of(
            "activity:signup:own",
            "attendance:checkin:own",
            "event:create:own",
            "event:edit:own",
            "player:edit:own",
            "registration:create:own",
            "invite:create:match",
            "content:create:own",
            DashboardPermissions.VIEW_ANY);

    private BackendPermissions() {
    }

    /** 外挂角色判定：后台准入与 B 端分区推导都需排除。 */
    public static boolean isGuest(Set<String> roles) {
        return roles != null && roles.contains(GUEST_ROLE);
    }

    public static boolean hasBackendPermission(Set<String> roles, Set<String> permissions) {
        if (isGuest(roles)) {
            return false;
        }
        return permissions != null && permissions.stream().anyMatch(permission -> !C_ONLY.contains(permission));
    }
}
