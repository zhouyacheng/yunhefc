package com.yunhefc.settings.application;

import java.util.regex.Pattern;

/**
 * 小程序最低版本号：三段 0–999 非负整数、无前导零（如 1.2.0）；空字符串表示不限制。
 */
final class MiniprogramVersionRules {

    private static final Pattern VERSION_PATTERN =
            Pattern.compile("^(0|[1-9]\\d{0,2})\\.(0|[1-9]\\d{0,2})\\.(0|[1-9]\\d{0,2})$");

    private MiniprogramVersionRules() {
    }

    /** 合法版本号：空字符串（不限制）或匹配三段格式；null 或格式非法返回 false。 */
    static boolean isValid(String raw) {
        return raw != null && (raw.isEmpty() || VERSION_PATTERN.matcher(raw).matches());
    }
}
