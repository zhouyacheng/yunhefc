package com.yunhefc.query.application;

import com.yunhefc.query.dto.CooperationDtos.CooperationView;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 相互配合统计快照端口：Redis 缓存 + 统计表读写，由 infrastructure 实现。
 */
public interface CooperationStatsPort {

    Optional<CooperationView> read(Long teamId);

    void upsertSnapshot(Long teamId, CooperationView view, LocalDateTime computedAt);

    void writeCache(Long teamId, CooperationView view);
}
