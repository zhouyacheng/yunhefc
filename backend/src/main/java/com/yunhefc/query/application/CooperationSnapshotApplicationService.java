package com.yunhefc.query.application;

import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 相互配合快照表写入：独立新事务提交，调用方在其提交后再刷新 Redis，避免缓存领先于数据库。
 */
@Service
@RequiredArgsConstructor
public class CooperationSnapshotApplicationService {

    private final CooperationStatsPort statsPort;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void upsert(Long teamId, CooperationView view, LocalDateTime computedAt) {
        statsPort.upsertSnapshot(teamId, view, computedAt);
    }
}
