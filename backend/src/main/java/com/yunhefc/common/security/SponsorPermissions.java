package com.yunhefc.common.security;

/**
 * 赞助域权限码（05 §5.1，P-187）。C 端公开列表免登录，不设 view 码。
 */
public final class SponsorPermissions {

    public static final String MANAGE_ANY = "sponsor:manage:any";

    private SponsorPermissions() {
    }
}
