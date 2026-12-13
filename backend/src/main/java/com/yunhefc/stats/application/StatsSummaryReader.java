package com.yunhefc.stats.application;

import com.yunhefc.stats.infrastructure.PlayerStatsSummaryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

/**
 * 汇总表只读访问；事务边界收在数据库查询内，缓存读写由调用方在事务外完成。
 */
@Component
@RequiredArgsConstructor
public class StatsSummaryReader {

    private final PlayerStatsSummaryMapper statsMapper;

    @Transactional(readOnly = true)
    public List<PlayerStatsRow> load(Long teamId, String season) {
        return load(teamId, List.of(season));
    }

    /** 多赛季批量读取，供看板按赛季汇总，避免逐季查询。 */
    @Transactional(readOnly = true)
    public List<PlayerStatsRow> load(Long teamId, Collection<String> seasons) {
        if (seasons == null || seasons.isEmpty()) {
            return List.of();
        }
        return statsMapper.selectBySeasons(teamId, seasons).stream()
                .map(summary -> PlayerStatsRow.of(summary, summary.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Long> playerIds(Long teamId, String season) {
        return statsMapper.selectPlayerIds(teamId, season);
    }

    /**
     * 汇总表已有赛季：用于清理由比赛删除/改赛季留下的残留行。
     */
    @Transactional(readOnly = true)
    public List<String> seasons(Long teamId) {
        return statsMapper.selectSeasons(teamId);
    }
}
