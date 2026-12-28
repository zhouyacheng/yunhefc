package com.yunhefc.query.infrastructure;

import com.yunhefc.infra.cache.CacheStore;
import com.yunhefc.query.application.DashboardCachePort;
import com.yunhefc.query.dto.TeamDashboardDtos.DashboardDataView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * 球队看板缓存：DBD-01 聚合结果缓存 10 分钟，缓存故障降级为实时查询。
 */
@Component
@RequiredArgsConstructor
public class DashboardCache implements DashboardCachePort {

    private static final String KEY_PREFIX = "yunhefc:dashboard:";
    private static final Duration TTL = Duration.ofMinutes(10);

    private final CacheStore cacheStore;

    @Override
    public Optional<DashboardDataView> read(Long teamId) {
        return cacheStore.read(key(teamId), DashboardDataView.class)
                .filter(DashboardCache::complete);
    }

    @Override
    public void write(Long teamId, DashboardDataView data) {
        cacheStore.write(key(teamId), data, TTL);
    }

    /** 旧载荷缺字段时按未命中处理，避免把 null 列表透传给前端。 */
    private static boolean complete(DashboardDataView data) {
        return data.window() != null
                && data.members() != null
                && data.positions() != null
                && data.regions() != null
                && data.seasonGoalsAssists() != null
                && data.monthlyGoalsAssists() != null
                && data.matchRegistrations() != null
                && data.ledgerMonthly() != null;
    }

    private static String key(Long teamId) {
        return KEY_PREFIX + teamId;
    }
}
