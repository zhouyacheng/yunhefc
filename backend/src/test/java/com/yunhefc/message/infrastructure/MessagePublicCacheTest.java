package com.yunhefc.message.infrastructure;

import com.yunhefc.infra.cache.CacheStore;
import com.yunhefc.message.application.MessagePublicCacheVersion;
import com.yunhefc.message.dto.MessageDtos.MessagePublic;
import com.yunhefc.message.dto.MessageDtos.MessagePublicList;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MessagePublicCacheTest {

    private static final String DATA_KEY = "yunhefc:message:public:1";
    private static final String VERSION_KEY = "yunhefc:message:public:version:1";
    private static final Long TEAM_ID = 1L;
    private static final String TOKEN = "v-current";
    private static final MessagePublicCacheVersion VERSION =
            new MessagePublicCacheVersion(TEAM_ID, TOKEN);

    private final CacheStore cacheStore = mock(CacheStore.class);
    private final MessagePublicCache cache = new MessagePublicCache(cacheStore);

    private final MessagePublicList list = new MessagePublicList(List.of(
            new MessagePublic(7L, "标题", "正文", LocalDateTime.of(2026, 12, 27, 10, 0))));

    @Test
    void currentVersionCreatesMissingToken() {
        when(cacheStore.read(VERSION_KEY, String.class)).thenReturn(Optional.empty());
        when(cacheStore.writeIfAbsent(eq(VERSION_KEY), anyString(), eq(Duration.ofDays(2))))
                .thenReturn(true);

        Optional<MessagePublicCacheVersion> version = cache.currentVersion(TEAM_ID);

        assertThat(version).isPresent();
        assertThat(version.get().teamId()).isEqualTo(TEAM_ID);
        assertThat(version.get().token()).isNotBlank();
    }

    @Test
    void currentVersionReturnsEmptyWhenRedisUnavailable() {
        when(cacheStore.read(VERSION_KEY, String.class)).thenReturn(Optional.empty());
        when(cacheStore.writeIfAbsent(eq(VERSION_KEY), anyString(), eq(Duration.ofDays(2))))
                .thenReturn(false);

        assertThat(cache.currentVersion(TEAM_ID)).isEmpty();
    }

    @Test
    void currentVersionReturnsWinningTokenOnRace() {
        when(cacheStore.read(VERSION_KEY, String.class))
                .thenReturn(Optional.empty(), Optional.of("winner"));
        when(cacheStore.writeIfAbsent(eq(VERSION_KEY), anyString(), eq(Duration.ofDays(2))))
                .thenReturn(false);

        assertThat(cache.currentVersion(TEAM_ID))
                .contains(new MessagePublicCacheVersion(TEAM_ID, "winner"));
    }

    @Test
    void matchingVersionHitsAndStaleVersionIsIgnored() {
        when(cacheStore.read(DATA_KEY, MessagePublicCache.CachedMessages.class))
                .thenReturn(Optional.of(new MessagePublicCache.CachedMessages(TOKEN,
                        list.items())));

        assertThat(cache.read(VERSION)).contains(list);
        assertThat(cache.read(new MessagePublicCacheVersion(TEAM_ID, "v-other"))).isEmpty();
    }

    @Test
    void payloadWithMissingVersionIsTreatedAsMiss() {
        when(cacheStore.read(DATA_KEY, MessagePublicCache.CachedMessages.class))
                .thenReturn(Optional.of(new MessagePublicCache.CachedMessages(null,
                        list.items())));

        assertThat(cache.read(VERSION)).isEmpty();
    }

    @Test
    void writeUsesOneDayTtlWhileVersionMatches() {
        when(cacheStore.read(VERSION_KEY, String.class)).thenReturn(Optional.of(TOKEN));

        cache.write(VERSION, list);

        verify(cacheStore).write(eq(DATA_KEY),
                eq(new MessagePublicCache.CachedMessages(TOKEN, list.items())),
                eq(Duration.ofDays(1)));
    }

    @Test
    void writeDiscardsStaleSnapshotAfterVersionChanged() {
        when(cacheStore.read(VERSION_KEY, String.class)).thenReturn(Optional.of("v-newer"));

        cache.write(VERSION, list);

        verify(cacheStore, never()).write(eq(DATA_KEY), any(), any(Duration.class));
    }

    @Test
    void evictReplacesVersionTokenAndDeletesDataKey() {
        when(cacheStore.writeForced(eq(VERSION_KEY), anyString(), eq(Duration.ofDays(2))))
                .thenReturn(true);

        cache.evict(TEAM_ID);

        verify(cacheStore).writeForced(eq(VERSION_KEY), anyString(), eq(Duration.ofDays(2)));
        verify(cacheStore).delete(DATA_KEY);
        verify(cacheStore, never()).delete(VERSION_KEY);
    }

    @Test
    void evictDeletesVersionKeyWhenTokenWriteFails() {
        when(cacheStore.writeForced(eq(VERSION_KEY), anyString(), eq(Duration.ofDays(2))))
                .thenReturn(false);

        cache.evict(TEAM_ID);

        verify(cacheStore).delete(VERSION_KEY);
        verify(cacheStore).delete(DATA_KEY);
    }
}
