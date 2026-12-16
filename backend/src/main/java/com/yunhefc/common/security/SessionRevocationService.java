package com.yunhefc.common.security;

import com.yunhefc.contracts.security.SessionRevocationPort;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 用户会话代数存储：会话签发时把当前代数写入 session 属性，每次请求比对；
 * 失效即写入新随机代数，使该用户此前签发的全部 C/B 会话（含无标记的存量会话）失配被拒。
 * Redis 缺失视为初始代数，上线前已签发的会话照常可用。
 * 失效代数键不设过期且与 Spring Session 共用 Redis，不存在键过期而旧会话仍存活的窗口；
 * Redis 异常向上抛出（fail-closed）：会话本身存于 Redis，认证不得降级放行。
 */
@Service
@RequiredArgsConstructor
public class SessionRevocationService implements SessionRevocationPort {

    static final String INITIAL_EPOCH = "0";
    private static final String KEY_PREFIX = "yunhefc:auth:session-epoch:";

    private final StringRedisTemplate redis;

    public String currentEpoch(Long userId) {
        return normalize(redis.opsForValue().get(key(userId)));
    }

    public boolean validate(Long userId, String sessionEpoch) {
        return normalize(sessionEpoch).equals(currentEpoch(userId));
    }

    @Override
    public void revokeAll(Long userId) {
        redis.opsForValue().set(key(userId), UUID.randomUUID().toString());
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? INITIAL_EPOCH : value;
    }

    private String key(Long userId) {
        return KEY_PREFIX + userId;
    }
}
