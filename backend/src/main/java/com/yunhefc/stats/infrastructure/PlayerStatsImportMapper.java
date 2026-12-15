package com.yunhefc.stats.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.stats.domain.PlayerStatsImport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 历史排行榜导入数据 Mapper；SQL 见 mapper/PlayerStatsImportMapper.xml。
 */
@Mapper
public interface PlayerStatsImportMapper extends BaseMapper<PlayerStatsImport> {

    List<PlayerStatsImport> selectActiveByTeam(@Param("teamId") Long teamId);

    PlayerStatsImport selectActiveByIdForUpdate(@Param("id") Long id, @Param("teamId") Long teamId);

    PlayerStatsImport selectByKeyForUpdate(@Param("teamId") Long teamId,
                                           @Param("playerId") Long playerId,
                                           @Param("season") String season,
                                           @Param("source") String source);

    /** 唯一键不释放：重新创建同键时复活伪删除行并复用原 id。 */
    int revive(PlayerStatsImport row);

    int softDelete(@Param("id") Long id, @Param("teamId") Long teamId,
                   @Param("updatedAt") LocalDateTime updatedAt);
}
