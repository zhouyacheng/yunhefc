package com.yunhefc.contracts.security;

public final class SessionKeys {

    public static final String C_USER_ID = "YHFC_C_USER_ID";
    public static final String B_USER_ID = "YHFC_B_USER_ID";
    /** 会话签发时的用户会话代数；无该属性的存量会话按初始代数处理。 */
    public static final String SESSION_EPOCH = "YHFC_SESSION_EPOCH";

    private SessionKeys() {
    }
}
