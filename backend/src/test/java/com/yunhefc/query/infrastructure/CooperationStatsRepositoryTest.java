package com.yunhefc.query.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.yunhefc.infra.cache.CacheStore;
import com.yunhefc.query.dto.CooperationDtos.CooperationPlayerView;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

class CooperationStatsRepositoryTest {

    private static final String KEY = "yunhefc:cooperation:1";

    private final CacheStore cacheStore = mock(CacheStore.class);
    private final CooperationStatsMapper mapper = mock(CooperationStatsMapper.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private CooperationStatsRepository repository;

    @BeforeEach
    void setUp() {
        repository = new CooperationStatsRepository(cacheStore, mapper, objectMapper);
    }

    @Test
    void cacheHitSkipsDatabase() {
        CooperationView cached = view(3);
        when(cacheStore.read(KEY, JsonNode.class)).thenReturn(Optional.of(node(cached)));

        Optional<CooperationView> result = repository.read(1L);

        assertThat(result).contains(cached);
        verify(mapper, never()).selectPayload(any());
        verify(cacheStore, never()).write(anyString(), any(), any());
    }

    @Test
    void databaseHitParsesPayloadAndRefillsCacheWithTenMinuteTtl() throws Exception {
        CooperationView stored = view(2);
        when(cacheStore.read(KEY, JsonNode.class)).thenReturn(Optional.empty());
        when(mapper.selectPayload(1L)).thenReturn(objectMapper.writeValueAsString(stored));

        Optional<CooperationView> result = repository.read(1L);

        assertThat(result).contains(stored);
        verify(cacheStore).write(KEY, stored, Duration.ofMinutes(10));
    }

    @Test
    void bothMissesReturnEmpty() {
        when(cacheStore.read(KEY, JsonNode.class)).thenReturn(Optional.empty());
        when(mapper.selectPayload(1L)).thenReturn(null);

        assertThat(repository.read(1L)).isEmpty();
        verify(cacheStore, never()).write(anyString(), any(), any());
    }

    @Test
    void nullListFieldsAreTreatedAsMiss() {
        CooperationView incomplete = new CooperationView(null, List.of(), List.of(), 0, 0);
        when(cacheStore.read(KEY, JsonNode.class)).thenReturn(Optional.of(node(incomplete)));
        when(mapper.selectPayload(1L)).thenReturn(node(incomplete).toString());

        assertThat(repository.read(1L)).isEmpty();
        verify(cacheStore, never()).write(anyString(), any(), any());
    }

    @Test
    void missingScalarFieldsAreTreatedAsMissInsteadOfDefaultingToZero() {
        ObjectNode missingTotals = (ObjectNode) node(view(2));
        missingTotals.remove("totalAssists");
        when(cacheStore.read(KEY, JsonNode.class)).thenReturn(Optional.of(missingTotals));
        when(mapper.selectPayload(1L)).thenReturn(missingTotals.toString());

        assertThat(repository.read(1L)).isEmpty();
        verify(cacheStore, never()).write(anyString(), any(), any());
    }

    @Test
    void malformedStoredPayloadIsTreatedAsMiss() {
        when(cacheStore.read(KEY, JsonNode.class)).thenReturn(Optional.empty());
        when(mapper.selectPayload(1L)).thenReturn("{not-json");

        assertThat(repository.read(1L)).isEmpty();
        verify(cacheStore, never()).write(anyString(), any(), any());
    }

    @Test
    void upsertSnapshotWritesDatabaseOnly() {
        CooperationView value = view(5);
        LocalDateTime computedAt = LocalDateTime.of(2026, 12, 21, 10, 0);

        repository.upsertSnapshot(1L, value, computedAt);

        verify(mapper).upsert(eq(1L), anyString(), eq(computedAt));
        verify(cacheStore, never()).write(anyString(), any(), any());
    }

    @Test
    void writeCacheWritesRedisWithTenMinuteTtl() {
        CooperationView value = view(5);

        repository.writeCache(1L, value);

        verify(cacheStore).write(KEY, value, Duration.ofMinutes(10));
    }

    private JsonNode node(CooperationView value) {
        return objectMapper.valueToTree(value);
    }

    private static CooperationView view(int assists) {
        return new CooperationView(
                List.of(new CooperationPlayerView(1L, "甲", 10, assists, 0)),
                List.of(),
                List.of(),
                assists,
                0);
    }
}
