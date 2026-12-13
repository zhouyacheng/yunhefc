package com.yunhefc.contracts.stats;

import java.util.Collection;
import java.util.List;

/**
 * 统计汇总只读端口：供 query 球队看板读取按赛季汇总的进球/助攻。
 */
public interface StatsSeasonReadPort {

    /**
     * 汇总指定在册球员的赛季进球/助攻：返回有当前在册球员汇总行的历史赛季与当前赛季
     * （按赛季升序，当前赛季无数据补 0）。
     */
    List<SeasonGoalsAssists> seasonGoalsAssists(Long teamId, Collection<Long> playerIds);
}
