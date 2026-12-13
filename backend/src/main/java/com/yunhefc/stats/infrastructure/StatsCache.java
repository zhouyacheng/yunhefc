package com.yunhefc.stats.infrastructure;

import com.fasterxml.jackson.core.type.TypeReference;
import com.yunhefc.infra.cache.CacheStore;
import com.yunhefc.stats.application.PlayerStatsRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 赛季统计缓存：汇总任务刷新，读接口缓存未命中回源汇总表；缓存故障降级到数据库。
 */
@Component
@RequiredArgsConstructor
public class StatsCache {

    private static final String KEY_PREFIX = "yunhefc:stats:";
    private static final TypeReference<List<PlayerStatsRow>> ROWS_TYPE = new TypeReference<>() {
    };

    private final CacheStore cacheStore;

    public Optional<List<PlayerStatsRow>> read(Long teamId, String season) {
        return cacheStore.read(key(teamId, season), ROWS_TYPE);
    }

    public void write(Long teamId, String season, List<PlayerStatsRow> rows) {
        cacheStore.write(key(teamId, season), rows);
    }

    private static String key(Long teamId, String season) {
        return KEY_PREFIX + teamId + ":" + season;
    }
}
