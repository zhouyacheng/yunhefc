package com.yunhefc.query.infrastructure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.infra.cache.CacheStore;
import com.yunhefc.query.application.CooperationStatsPort;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 相互配合统计快照：Redis 缓存 10 分钟，未命中回源统计表并回填；写统计表后刷新缓存。
 */
@Component
@RequiredArgsConstructor
public class CooperationStatsRepository implements CooperationStatsPort {

    private static final Logger log = LoggerFactory.getLogger(CooperationStatsRepository.class);

    private static final String KEY_PREFIX = "yunhefc:cooperation:";
    private static final Duration TTL = Duration.ofMinutes(10);

    private final CacheStore cacheStore;
    private final CooperationStatsMapper mapper;
    private final ObjectMapper objectMapper;

    @Override
    public Optional<CooperationView> read(Long teamId) {
        String key = key(teamId);
        Optional<CooperationView> cached = cacheStore.read(key, JsonNode.class)
                .flatMap(node -> parse(node, teamId));
        if (cached.isPresent()) {
            return cached;
        }
        String payload = mapper.selectPayload(teamId);
        if (payload == null || payload.isBlank()) {
            return Optional.empty();
        }
        try {
            Optional<CooperationView> stored = parse(objectMapper.readTree(payload), teamId);
            stored.ifPresent(view -> cacheStore.write(key, view, TTL));
            return stored;
        } catch (JsonProcessingException ex) {
            log.warn("cooperation stats payload parse failed, teamId={}", teamId, ex);
            return Optional.empty();
        }
    }

    @Override
    public void upsertSnapshot(Long teamId, CooperationView view, LocalDateTime computedAt) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(view);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("cooperation stats serialize failed", ex);
        }
        mapper.upsert(teamId, payload, computedAt);
    }

    @Override
    public void writeCache(Long teamId, CooperationView view) {
        cacheStore.write(key(teamId), view, TTL);
    }

    private Optional<CooperationView> parse(JsonNode node, Long teamId) {
        if (!complete(node)) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.treeToValue(node, CooperationView.class));
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            log.warn("cooperation stats payload invalid, teamId={}", teamId, ex);
            return Optional.empty();
        }
    }

    /** 载荷缺字段或字段类型不符时按未命中处理，避免把 null/0 兜底值当作有效快照。 */
    private static boolean complete(JsonNode node) {
        return node != null
                && node.isObject()
                && node.path("players").isArray()
                && node.path("cells").isArray()
                && node.path("topPairs").isArray()
                && node.path("totalAssists").isIntegralNumber()
                && node.path("guestInvolvedAssists").isIntegralNumber();
    }

    private static String key(Long teamId) {
        return KEY_PREFIX + teamId;
    }
}
