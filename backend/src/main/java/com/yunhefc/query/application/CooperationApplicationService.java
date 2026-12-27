package com.yunhefc.query.application;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 相互配合（助攻）只读统计（COOP-01）：优先读取定时任务写入的快照（Redis → 统计表），
 * 快照缺失时实时聚合并回填；刷新入口供定时任务每 5 分钟重算统计表与缓存。
 */
@Service
@RequiredArgsConstructor
public class CooperationApplicationService {

    private static final Logger log = LoggerFactory.getLogger(CooperationApplicationService.class);

    private final TeamReadPort teamReadPort;
    private final CooperationDataService dataService;
    private final CooperationStatsPort statsPort;
    private final CooperationSnapshotApplicationService snapshotService;

    public CooperationView cooperation() {
        Long teamId = teamReadPort.currentTeamId();
        Optional<CooperationView> snapshot = statsPort.read(teamId);
        if (snapshot.isPresent()) {
            return snapshot.get();
        }
        CooperationView view = dataService.compute(teamId);
        try {
            writeSnapshot(teamId, view);
        } catch (RuntimeException ex) {
            // 兜底回填失败不影响本次只读响应，下一次请求继续实时计算。
            log.warn("cooperation stats backfill failed, teamId={}", teamId, ex);
        }
        return view;
    }

    /**
     * 定时任务入口：全量重算并写入统计表与 Redis；失败向上抛出由任务记录错误并保留旧快照。
     */
    public CooperationView refresh() {
        return refreshForTeam(teamReadPort.currentTeamId());
    }

    /**
     * 指定球队重算并写入统计表与 Redis（P-254 移除球员后立即刷新使用）。
     */
    public CooperationView refreshForTeam(Long teamId) {
        CooperationView view = dataService.compute(teamId);
        writeSnapshot(teamId, view);
        return view;
    }

    private void writeSnapshot(Long teamId, CooperationView view) {
        snapshotService.upsert(teamId, view, ShanghaiTime.now());
        statsPort.writeCache(teamId, view);
    }
}
