package com.yunhefc.stats.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.stats.domain.PlayerStatsSummary;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface PlayerStatsSummaryMapper extends BaseMapper<PlayerStatsSummary> {

    @Select("""
            SELECT player_id
            FROM player_stats_summary
            WHERE team_id = #{teamId} AND season = #{season} AND is_deleted = 0
            """)
    List<Long> selectPlayerIds(@Param("teamId") Long teamId, @Param("season") String season);

    @Select("""
            SELECT DISTINCT season
            FROM player_stats_summary
            WHERE team_id = #{teamId} AND is_deleted = 0
            ORDER BY season
            """)
    List<String> selectSeasons(@Param("teamId") Long teamId);

    /** 多赛季批量读取，供看板按赛季汇总；SQL 见 mapper/PlayerStatsSummaryMapper.xml。 */
    List<PlayerStatsSummary> selectBySeasons(@Param("teamId") Long teamId,
                                             @Param("seasons") Collection<String> seasons);

    /**
     * 按 (team_id, player_id, season) 批量覆盖；重复执行结果一致。
     */
    @Insert("""
            <script>
            INSERT INTO player_stats_summary
                (team_id, player_id, season, appearances, goals, assists,
                 internal_appearances, internal_wins, own_goals, created_at, updated_at, is_deleted)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.teamId}, #{row.playerId}, #{row.season}, #{row.appearances}, #{row.goals},
                 #{row.assists}, #{row.internalAppearances}, #{row.internalWins}, #{row.ownGoals},
                 #{now}, #{now}, 0)
            </foreach>
            ON DUPLICATE KEY UPDATE
                appearances = VALUES(appearances),
                goals = VALUES(goals),
                assists = VALUES(assists),
                internal_appearances = VALUES(internal_appearances),
                internal_wins = VALUES(internal_wins),
                own_goals = VALUES(own_goals),
                is_deleted = 0,
                updated_at = VALUES(updated_at)
            </script>
            """)
    int upsertBatch(@Param("rows") List<PlayerStatsSummary> rows, @Param("now") LocalDateTime now);
}
