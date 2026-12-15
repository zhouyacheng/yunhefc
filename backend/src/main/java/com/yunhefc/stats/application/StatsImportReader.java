package com.yunhefc.stats.application;

import com.yunhefc.stats.infrastructure.PlayerStatsImportMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 排行榜导入基线只读访问；按赛季分组由调用方完成。
 */
@Component
@RequiredArgsConstructor
public class StatsImportReader {

    private final PlayerStatsImportMapper mapper;

    @Transactional(readOnly = true)
    public List<StatsImportRow> loadLeaderboardBaseline(Long teamId) {
        return mapper.selectActiveByTeam(teamId).stream()
                .map(row -> new StatsImportRow(row.getPlayerId(), row.getSeason(),
                        row.getAppearances(), row.getGoals(), row.getAssists()))
                .toList();
    }
}
