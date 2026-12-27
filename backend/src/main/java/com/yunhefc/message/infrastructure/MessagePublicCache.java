package com.yunhefc.message.infrastructure;

import com.yunhefc.infra.cache.CacheStore;
import com.yunhefc.message.application.MessagePublicCachePort;
import com.yunhefc.message.application.MessagePublicCacheVersion;
import com.yunhefc.message.dto.MessageDtos.MessagePublic;
import com.yunhefc.message.dto.MessageDtos.MessagePublicList;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * C 端公共消息缓存（MSC-01）：Redis 缓存 1 天，未命中回源数据库。
 * 数据键载荷带版本令牌并与版本键比对；失效时替换令牌再删键，避免回源旧快照覆盖失效结果。
 */
@Component
@RequiredArgsConstructor
public class MessagePublicCache implements MessagePublicCachePort {

    private static final String KEY_PREFIX = "yunhefc:message:public:";
    private static final String VERSION_KEY_PREFIX = "yunhefc:message:public:version:";
    private static final Duration TTL = Duration.ofDays(1);
    private static final Duration VERSION_TTL = Duration.ofDays(2);

    private final CacheStore cacheStore;

    @Override
    public Optional<MessagePublicCacheVersion> currentVersion(Long teamId) {
        String versionKey = versionKey(teamId);
        Optional<String> existing = cacheStore.read(versionKey, String.class);
        if (existing.isPresent()) {
            return existing.map(token -> new MessagePublicCacheVersion(teamId, token));
        }
        String token = UUID.randomUUID().toString();
        if (cacheStore.writeIfAbsent(versionKey, token, VERSION_TTL)) {
            return Optional.of(new MessagePublicCacheVersion(teamId, token));
        }
        // 并发初始化输给对方时读取胜出令牌；Redis 故障时返回空，由调用方直接回源数据库。
        return cacheStore.read(versionKey, String.class)
                .map(winner -> new MessagePublicCacheVersion(teamId, winner));
    }

    @Override
    public Optional<MessagePublicList> read(MessagePublicCacheVersion version) {
        return cacheStore.read(key(version.teamId()), CachedMessages.class)
                .filter(cached -> Objects.equals(version.token(), cached.version())
                        && cached.items() != null)
                .map(cached -> new MessagePublicList(cached.items()));
    }

    @Override
    public void write(MessagePublicCacheVersion version, MessagePublicList list) {
        boolean current = currentVersion(version.teamId())
                .map(latest -> Objects.equals(latest.token(), version.token()))
                .orElse(false);
        if (!current) {
            return;
        }
        cacheStore.write(key(version.teamId()),
                new CachedMessages(version.token(), list.items()), TTL);
    }

    @Override
    public void evict(Long teamId) {
        String versionKey = versionKey(teamId);
        if (!cacheStore.writeForced(versionKey, UUID.randomUUID().toString(), VERSION_TTL)) {
            cacheStore.delete(versionKey);
        }
        cacheStore.delete(key(teamId));
    }

    private static String key(Long teamId) {
        return KEY_PREFIX + teamId;
    }

    private static String versionKey(Long teamId) {
        return VERSION_KEY_PREFIX + teamId;
    }

    record CachedMessages(String version, List<MessagePublic> items) {
    }
}
