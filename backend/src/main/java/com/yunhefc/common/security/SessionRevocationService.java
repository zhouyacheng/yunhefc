package com.yunhefc.common.security;

import com.yunhefc.common.config.SessionProperties;
import com.yunhefc.contracts.security.SessionRevocationPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * 用户会话代数存储：会话签发时把当前代数写入 session 属性，每次请求比对；
 * 失效即写入新随机代数，使该用户此前签发的全部 C/B 会话（含无标记的存量会话）失配被拒。
 * Redis 缺失视为初始代数，上线前已签发的会话照常可用。
 */
@Service
public class SessionRevocationService implements SessionRevocationPort {

    static final String INITIAL_EPOCH = "0";
    private static final String KEY_PREFIX = "yunhefc:auth:session-epoch:";

    private final StringRedisTemplate redis;
    private final Duration keyTtl;

    public SessionRevocationService(StringRedisTemplate redis, SessionProperties properties) {
        this.redis = redis;
        this.keyTtl = properties.cTtl().compareTo(properties.bTtl()) >= 0
                ? properties.cTtl() : properties.bTtl();
    }

    public String currentEpoch(Long userId) {
        String value = redis.opsForValue().get(key(userId));
        return value == null || value.isBlank() ? INITIAL_EPOCH : value;
    }

    public boolean isCurrent(Long userId, String sessionEpoch) {
        String current = currentEpoch(userId);
        String stored = sessionEpoch == null || sessionEpoch.isBlank() ? INITIAL_EPOCH : sessionEpoch;
        if (!stored.equals(current)) {
            return false;
        }
        if (!INITIAL_EPOCH.equals(current)) {
            // 失效后仍活跃的新会话保持代数键存活，避免键过期后误判失效
            redis.expire(key(userId), keyTtl);
        }
        return true;
    }

    @Override
    public void revokeAll(Long userId) {
        redis.opsForValue().set(key(userId), UUID.randomUUID().toString(), keyTtl);
    }

    private String key(Long userId) {
        return KEY_PREFIX + userId;
    }
}
