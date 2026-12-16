package com.yunhefc.common.security;

import com.yunhefc.contracts.security.SessionRevocationPort;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 用户会话代数存储：会话签发时把当前代数写入 session 属性，每次请求比对；
 * 失效即写入新随机代数，使该用户此前签发的全部 C/B 会话（含无标记的存量会话）失配被拒。
 * 代数键常驻且与 Spring Session 共用 Redis，不存在键过期而旧会话仍存活的窗口；
 * Redis 异常向上抛出（fail-closed）：会话本身存于 Redis，认证不得降级放行。
 */
@Service
@RequiredArgsConstructor
public class SessionRevocationService implements SessionRevocationPort {

    private static final String KEY_PREFIX = "yunhefc:auth:session-epoch:";
    private static final String ACTIVE_PREFIX = "a:";
    private static final String REVOKED_PREFIX = "r:";

    private final StringRedisTemplate redis;

    /** 签发新会话时读取当前代数；从未失效的用户原子初始化随机初始代数，不返回固定常量。 */
    public String epochForNewSession(Long userId) {
        String key = key(userId);
        String existing = redis.opsForValue().get(key);
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        String candidate = ACTIVE_PREFIX + UUID.randomUUID();
        if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, candidate))) {
            return candidate;
        }
        String raced = redis.opsForValue().get(key);
        if (raced == null || raced.isBlank()) {
            throw new IllegalStateException("会话代数不可用");
        }
        return raced;
    }

    public boolean validate(Long userId, String sessionEpoch) {
        String current = redis.opsForValue().get(key(userId));
        boolean missing = current == null || current.isBlank();
        if (sessionEpoch == null || sessionEpoch.isBlank()) {
            // 上线前存量会话无标记：从未失效（键缺失或初始代数）时有效，失效后拒绝
            return missing || current.startsWith(ACTIVE_PREFIX);
        }
        // 新会话必须命中代数键；键缺失按 fail-closed 拒绝，避免键丢失后旧会话复活
        return !missing && sessionEpoch.equals(current);
    }

    @Override
    public void revokeAll(Long userId) {
        redis.opsForValue().set(key(userId), REVOKED_PREFIX + UUID.randomUUID());
    }

    private String key(Long userId) {
        return KEY_PREFIX + userId;
    }
}
