package com.yunhefc.infra.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Redis JSON 缓存网关：统一序列化与 fail-open 降级，业务域不直接使用 RedisTemplate。
 * 读、写与条件写失败后只记 WARN 并开启 5 秒进程内熔断（JVM 级全局，影响所有缓存域），
 * 熔断窗口内直接降级避免重复超时阻塞主流程；删除与失效写入（writeForced）不受熔断影响。
 */
@Component
@RequiredArgsConstructor
public class CacheStore {

    private static final Logger log = LoggerFactory.getLogger(CacheStore.class);
    private static final long FAILURE_COOLDOWN_MILLIS = 5_000L;

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private volatile long circuitOpenUntilNanos;

    public <T> Optional<T> read(String key, Class<T> type) {
        return read(key, payload -> objectMapper.readValue(payload, type));
    }

    public <T> Optional<T> read(String key, TypeReference<T> type) {
        return read(key, payload -> objectMapper.readValue(payload, type));
    }

    public boolean write(String key, Object value) {
        return write(key, value, null);
    }

    public boolean write(String key, Object value, Duration ttl) {
        return !circuitOpen() && doWrite(key, value, ttl);
    }

    /** 失效类写入：不受熔断影响，Redis 故障时仍尝试一次并记 WARN。 */
    public boolean writeForced(String key, Object value, Duration ttl) {
        return doWrite(key, value, ttl);
    }

    private boolean doWrite(String key, Object value, Duration ttl) {
        String payload = serialize(key, value);
        if (payload == null) {
            return false;
        }
        return guard("write", key, false, () -> {
            if (ttl == null) {
                redis.opsForValue().set(key, payload);
            } else {
                redis.opsForValue().set(key, payload, ttl);
            }
            return true;
        });
    }

    public boolean writeIfAbsent(String key, Object value, Duration ttl) {
        if (circuitOpen()) {
            return false;
        }
        String payload = serialize(key, value);
        if (payload == null) {
            return false;
        }
        return guard("writeIfAbsent", key, false,
                () -> Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, payload, ttl)));
    }

    /** 删除不受熔断影响：失效路径在 Redis 恢复后必须能删除旧数据键。 */
    public void delete(String key) {
        guard("delete", key, false, () -> {
            redis.delete(key);
            return true;
        });
    }

    private String serialize(String key, Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (RuntimeException | JsonProcessingException ex) {
            log.warn("cache serialize failed, key={}", key, ex);
            return null;
        }
    }

    private boolean circuitOpen() {
        long until = circuitOpenUntilNanos;
        return until != 0 && System.nanoTime() - until < 0;
    }

    private void markFailure() {
        circuitOpenUntilNanos = System.nanoTime()
                + TimeUnit.MILLISECONDS.toNanos(FAILURE_COOLDOWN_MILLIS);
    }

    private <T> T guard(String action, String key, T fallback, Supplier<T> call) {
        try {
            return call.get();
        } catch (RuntimeException ex) {
            markFailure();
            log.warn("cache {} failed, key={}", action, key, ex);
            return fallback;
        }
    }

    private <T> Optional<T> read(String key, PayloadParser<T> parser) {
        if (circuitOpen()) {
            return Optional.empty();
        }
        String payload = guard("read", key, null, () -> redis.opsForValue().get(key));
        if (payload == null || payload.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(parser.parse(payload));
        } catch (RuntimeException | JsonProcessingException ex) {
            log.warn("cache payload parse failed, key={}", key, ex);
            return Optional.empty();
        }
    }

    @FunctionalInterface
    private interface PayloadParser<T> {
        T parse(String payload) throws JsonProcessingException;
    }
}
