package com.yunhefc.common.security;

import java.util.regex.Pattern;

/** 手机号规则：大陆 11 位；注册、绑定、换绑与管理员建档共用。 */
public final class PhonePolicy {

    public static final String REGEX = "^1\\d{10}$";

    private static final Pattern PATTERN = Pattern.compile(REGEX);

    private PhonePolicy() {
    }

    public static boolean matches(String phone) {
        return phone != null && PATTERN.matcher(phone).matches();
    }
}
