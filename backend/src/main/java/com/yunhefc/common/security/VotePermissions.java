package com.yunhefc.common.security;

/**
 * 投票域权限码（05 §5.1，P-175）。集中定义，避免服务与通知处理器各写一份字面量。
 */
public final class VotePermissions {

    public static final String VIEW_ANY = "vote:view:any";
    public static final String CREATE_ANY = "vote:create:any";
    public static final String MANAGE_ANY = "vote:manage:any";

    private VotePermissions() {
    }
}
