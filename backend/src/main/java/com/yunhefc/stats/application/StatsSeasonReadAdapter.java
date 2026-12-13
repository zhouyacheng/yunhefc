package com.yunhefc.stats.application;

import com.yunhefc.contracts.stats.SeasonGoalsAssists;
import com.yunhefc.contracts.stats.StatsSeasonReadPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 统计汇总只读端口实现：按赛季汇总当前在册球员的进球/助攻，供球队看板使用。
 */
@Component
@RequiredArgsConstructor
public class StatsSeasonReadAdapter implements StatsSeasonReadPort {

    private final StatsSummaryReader summaryReader;

    @Override
    public List<SeasonGoalsAssists> seasonGoalsAssists(Long teamId, Collection<Long> playerIds) {
        Set<Long> roster = new HashSet<>(playerIds);
        String current = StatsSeasonResolver.current();
        Set<String> seasons = new TreeSet<>(summaryReader.seasons(teamId));
        seasons.removeIf(season -> !StatsSeasonResolver.isSeason(season) || season.compareTo(current) > 0);
        seasons.add(current);

        Map<String, List<PlayerStatsRow>> bySeason = summaryReader.load(teamId, seasons).stream()
                .filter(row -> roster.contains(row.playerId()))
                .collect(Collectors.groupingBy(PlayerStatsRow::season));

        List<SeasonGoalsAssists> rows = new ArrayList<>(seasons.size());
        for (String season : seasons) {
            List<PlayerStatsRow> seasonRows = bySeason.get(season);
            if (seasonRows == null && !season.equals(current)) {
                // 历史赛季只剩已离队球员的残留行，不展示 0 值柱。
                continue;
            }
            int goals = 0;
            int assists = 0;
            if (seasonRows != null) {
                for (PlayerStatsRow row : seasonRows) {
                    goals += row.goals();
                    assists += row.assists();
                }
            }
            rows.add(new SeasonGoalsAssists(season, goals, assists));
        }
        return rows;
    }
}
