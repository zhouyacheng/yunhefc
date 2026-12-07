package com.yunhefc.common.security;

/**
 * 季度固定小组域权限码（05 §5.1，P-191）。
 */
public final class FixedGroupPermissions {

    public static final String VIEW_ANY = "fixedgroup:view:any";
    public static final String MANAGE_ANY = "fixedgroup:manage:any";

    private FixedGroupPermissions() {
    }
}
