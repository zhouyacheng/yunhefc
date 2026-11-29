package com.yunhefc.contracts.security;

/**
 * 账号状态编码（{@code auth.domain.UserStatus} 的 0/1/2）；contracts 不依赖 auth 域枚举，
 * 集中在此避免跨域调用方各自硬编码。
 */
public final class UserAccountStatusCodes {

    public static final int PENDING = 0;
    public static final int ACTIVE = 1;
    public static final int DISABLED = 2;

    private UserAccountStatusCodes() {
    }
}
