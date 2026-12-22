package com.yunhefc.query.infrastructure;

import com.yunhefc.infra.cache.CacheStore;
import com.yunhefc.query.application.ShareCoverCachePort;
import com.yunhefc.query.application.ShareCoverKey;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

/**
 * 分享封面缓存：渲染后的 PNG 以 Base64 存入 Redis，TTL 5 分钟（与 HTTP Cache-Control 同口径）；
 * Redis 故障、旧值无法解码或非 PNG 载荷时按未命中降级实时渲染。
 */
@Component
@RequiredArgsConstructor
public class ShareCoverCache implements ShareCoverCachePort {

    private static final Logger log = LoggerFactory.getLogger(ShareCoverCache.class);
    private static final String KEY_PREFIX = "yunhefc:share-cover:";
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final byte[] PNG_MAGIC = {
            (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private final CacheStore cacheStore;

    @Override
    public Optional<byte[]> read(ShareCoverKey key) {
        String redisKey = KEY_PREFIX + key.suffix();
        return cacheStore.read(redisKey, String.class).flatMap(payload -> decode(redisKey, payload));
    }

    @Override
    public void write(ShareCoverKey key, byte[] png) {
        String redisKey = KEY_PREFIX + key.suffix();
        cacheStore.write(redisKey, Base64.getEncoder().encodeToString(png), TTL);
    }

    private static Optional<byte[]> decode(String key, String payload) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(payload);
        } catch (IllegalArgumentException ex) {
            log.warn("share cover cache payload invalid, key={}", key, ex);
            return Optional.empty();
        }
        if (!isPng(bytes)) {
            log.warn("share cover cache payload is not png, key={}", key);
            return Optional.empty();
        }
        return Optional.of(bytes);
    }

    private static boolean isPng(byte[] bytes) {
        if (bytes.length < PNG_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (bytes[i] != PNG_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }
}
