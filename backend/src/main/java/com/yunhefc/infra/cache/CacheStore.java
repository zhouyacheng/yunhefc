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

/**
 * Redis JSON 缓存网关：统一序列化与 fail-open 降级，业务域不直接使用 RedisTemplate。
 */
@Component
@RequiredArgsConstructor
public class CacheStore {

    private static final Logger log = LoggerFactory.getLogger(CacheStore.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public <T> Optional<T> read(String key, Class<T> type) {
        return read(key, payload -> objectMapper.readValue(payload, type));
    }

    public <T> Optional<T> read(String key, TypeReference<T> type) {
        return read(key, payload -> objectMapper.readValue(payload, type));
    }

    public void write(String key, Object value) {
        write(key, value, null);
    }

    public void write(String key, Object value, Duration ttl) {
        try {
            String payload = objectMapper.writeValueAsString(value);
            if (ttl == null) {
                redis.opsForValue().set(key, payload);
            } else {
                redis.opsForValue().set(key, payload, ttl);
            }
        } catch (RuntimeException | JsonProcessingException ex) {
            log.warn("cache write failed, key={}", key, ex);
        }
    }

    private <T> Optional<T> read(String key, PayloadParser<T> parser) {
        try {
            String payload = redis.opsForValue().get(key);
            if (payload == null || payload.isBlank()) {
                return Optional.empty();
            }
            return Optional.ofNullable(parser.parse(payload));
        } catch (RuntimeException | JsonProcessingException ex) {
            log.warn("cache read failed, key={}", key, ex);
            return Optional.empty();
        }
    }

    @FunctionalInterface
    private interface PayloadParser<T> {
        T parse(String payload) throws JsonProcessingException;
    }
}
