package com.yunhefc.fixedgroup.domain;

import com.yunhefc.common.security.Hashing;

import java.util.Collection;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 周期名单指纹：正式 ACTIVE 球员 ID 去重升序逗号连接后 SHA-256（04 §5.41）。
 */
public final class FixedGroupFingerprint {

    private FixedGroupFingerprint() {
    }

    public static String of(Collection<Long> playerIds) {
        String joined = playerIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
        return Hashing.sha256(joined);
    }
}
