package com.yunhefc.common.security;

/**
 * 公共消息域权限码（05 §5.1，P-224）。C 端读取仅需登录，不设 view 码。
 */
public final class MessagePermissions {

    public static final String MANAGE_ANY = "message:manage:any";

    private MessagePermissions() {
    }
}
