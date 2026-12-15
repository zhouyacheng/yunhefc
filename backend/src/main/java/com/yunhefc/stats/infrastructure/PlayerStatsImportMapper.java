package com.yunhefc.stats.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.stats.domain.PlayerStatsImport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PlayerStatsImportMapper extends BaseMapper<PlayerStatsImport> {

    @Select("""
            SELECT id, team_id, player_id, season, source, legacy_player_id,
                   appearances, goals, assists, imported_at, created_at, updated_at, is_deleted
            FROM player_stats_import
            WHERE team_id = #{teamId} AND source = #{source} AND is_deleted = 0
            ORDER BY season, player_id
            """)
    List<PlayerStatsImport> selectActive(@Param("teamId") Long teamId,
                                         @Param("source") String source);
}
