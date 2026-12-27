package com.yunhefc.infra.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CacheStoreTest {

    private static final String KEY = "yunhefc:test:key";

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final CacheStore cacheStore = new CacheStore(redis, new ObjectMapper());

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOps);
    }

    @Test
    void readFailureDegradesToEmpty() {
        when(valueOps.get(KEY)).thenThrow(new RuntimeException("redis down"));

        assertThat(cacheStore.read(KEY, String.class)).isEmpty();
    }

    @Test
    void writeDeleteAndWriteIfAbsentFailuresDoNotPropagate() {
        doThrow(new RuntimeException("redis down"))
                .when(valueOps).set(eq(KEY), anyString(), any(Duration.class));
        when(redis.delete(KEY)).thenThrow(new RuntimeException("redis down"));
        when(valueOps.setIfAbsent(eq(KEY), anyString(), any(Duration.class)))
                .thenThrow(new RuntimeException("redis down"));

        assertThat(cacheStore.write(KEY, "v", Duration.ofMinutes(1))).isFalse();
        assertThat(cacheStore.writeIfAbsent(KEY, "v", Duration.ofMinutes(1))).isFalse();
        assertThatCode(() -> cacheStore.delete(KEY)).doesNotThrowAnyException();
        verify(valueOps).set(eq(KEY), anyString(), any(Duration.class));
    }

    @Test
    void failureOpensCircuitForReadWriteWhileForcedWriteAndDeleteStillReachRedis() {
        when(valueOps.get(KEY)).thenThrow(new RuntimeException("redis down"));
        assertThat(cacheStore.read(KEY, String.class)).isEmpty();

        assertThat(cacheStore.read(KEY, String.class)).isEmpty();
        assertThat(cacheStore.write(KEY, "v", Duration.ofMinutes(1))).isFalse();
        assertThat(cacheStore.writeIfAbsent(KEY, "v", Duration.ofMinutes(1))).isFalse();
        assertThat(cacheStore.writeForced(KEY, "v", Duration.ofMinutes(1))).isTrue();
        cacheStore.delete(KEY);

        verify(valueOps).get(KEY);
        verify(valueOps).set(KEY, "\"v\"", Duration.ofMinutes(1));
        verify(valueOps, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
        verify(redis).delete(KEY);
    }

    @Test
    void parseRuntimeFailureDegradesToEmptyWithoutOpeningCircuit() throws Exception {
        ObjectMapper brokenMapper = mock(ObjectMapper.class);
        when(brokenMapper.readValue(anyString(), eq(String.class)))
                .thenThrow(new IllegalStateException("boom"));
        CacheStore brokenStore = new CacheStore(redis, brokenMapper);
        when(valueOps.get(KEY)).thenReturn("\"v\"");

        assertThat(brokenStore.read(KEY, String.class)).isEmpty();
        assertThat(brokenStore.read(KEY, String.class)).isEmpty();
        verify(valueOps, times(2)).get(KEY);
    }

    @Test
    void writeAndWriteIfAbsentReturnResult() {
        when(valueOps.setIfAbsent(eq(KEY), anyString(), any(Duration.class))).thenReturn(true);

        assertThat(cacheStore.write(KEY, "v", Duration.ofMinutes(1))).isTrue();
        assertThat(cacheStore.writeIfAbsent(KEY, "v", Duration.ofMinutes(1))).isTrue();
        verify(valueOps).set(KEY, "\"v\"", Duration.ofMinutes(1));
    }

    @Test
    void serializeRuntimeFailureDoesNotPropagate() throws Exception {
        ObjectMapper brokenMapper = mock(ObjectMapper.class);
        when(brokenMapper.writeValueAsString(any())).thenThrow(new IllegalStateException("boom"));
        CacheStore brokenStore = new CacheStore(redis, brokenMapper);

        assertThat(brokenStore.write(KEY, new Object(), Duration.ofMinutes(1))).isFalse();
        assertThat(brokenStore.writeIfAbsent(KEY, new Object(), Duration.ofMinutes(1))).isFalse();
        verify(redis, never()).opsForValue();
    }
}
