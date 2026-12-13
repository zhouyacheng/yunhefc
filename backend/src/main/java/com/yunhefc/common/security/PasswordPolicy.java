package com.yunhefc.common.security;

import java.util.regex.Pattern;

/** AUTH-01/03 密码规则：8–64 位且同时包含字母和数字。 */
public final class PasswordPolicy {

    public static final String MESSAGE = "密码需为 8–64 位且同时包含字母和数字";

    private static final Pattern PATTERN = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,64}$");

    private PasswordPolicy() {
    }

    public static boolean isValid(String password) {
        return password != null && PATTERN.matcher(password).matches();
    }
}
