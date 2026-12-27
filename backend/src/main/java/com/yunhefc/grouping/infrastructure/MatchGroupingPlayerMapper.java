package com.yunhefc.grouping.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.grouping.domain.MatchGroupingPlayer;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

@Mapper
public interface MatchGroupingPlayerMapper extends BaseMapper<MatchGroupingPlayer> {

    @Select("""
            SELECT id, grouping_id, player_id, team, is_captain, manual_score, auto_score, final_score,
                   created_at, is_deleted
            FROM match_grouping_player
            WHERE grouping_id = #{groupingId}
            ORDER BY player_id
            """)
    List<MatchGroupingPlayer> selectByGroupingId(@Param("groupingId") Long groupingId);

    @Select("""
            <script>
            SELECT id, grouping_id, player_id, team, is_captain, manual_score, auto_score, final_score,
                   created_at, is_deleted
            FROM match_grouping_player
            WHERE grouping_id IN
            <foreach collection="groupingIds" item="groupingId" open="(" separator="," close=")">
                #{groupingId}
            </foreach>
            ORDER BY grouping_id, player_id
            </script>
            """)
    List<MatchGroupingPlayer> selectByGroupingIds(@Param("groupingIds") Collection<Long> groupingIds);

    @Delete("DELETE FROM match_grouping_player WHERE grouping_id = #{groupingId}")
    int deleteByGroupingId(@Param("groupingId") Long groupingId);

    // P-254 已结束比赛移除球员时移出分组成员（物理删除，与分组清除/比赛删除级联口径一致）。
    @Delete("""
            DELETE FROM match_grouping_player
            WHERE grouping_id = #{groupingId} AND player_id = #{playerId}
            """)
    int deleteByGroupingAndPlayer(@Param("groupingId") Long groupingId,
                                  @Param("playerId") Long playerId);

    // 调整分组只改归属，保留成员行 id、分数快照与 created_at（04 §5.20）。
    @Update("""
            UPDATE match_grouping_player
            SET team = #{team}
            WHERE grouping_id = #{groupingId} AND player_id = #{playerId}
            """)
    int updateTeam(@Param("groupingId") Long groupingId,
                   @Param("playerId") Long playerId,
                   @Param("team") int team);

    // 调整分组批量同步队长标记（两队各至多一位），避免逐行 SQL。
    @Update("""
            UPDATE match_grouping_player
            SET is_captain = 0
            WHERE grouping_id = #{groupingId} AND is_captain = 1 AND is_deleted = 0
            """)
    int clearCaptains(@Param("groupingId") Long groupingId);

    @Update("""
            <script>
            UPDATE match_grouping_player
            SET is_captain = CASE WHEN player_id IN
                <foreach collection="captainIds" item="playerId" open="(" separator="," close=")">
                    #{playerId}
                </foreach>
                THEN 1 ELSE 0 END
            WHERE grouping_id = #{groupingId} AND is_deleted = 0
              AND (is_captain = 1 OR player_id IN
                <foreach collection="captainIds" item="playerId" open="(" separator="," close=")">
                    #{playerId}
                </foreach>)
            </script>
            """)
    int syncCaptains(@Param("groupingId") Long groupingId,
                     @Param("captainIds") Collection<Long> captainIds);

    @Insert("""
            <script>
            INSERT INTO match_grouping_player
                (grouping_id, player_id, team, is_captain, manual_score, auto_score, final_score)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.groupingId}, #{row.playerId}, #{row.team}, #{row.isCaptain}, #{row.manualScore},
                 #{row.autoScore}, #{row.finalScore})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<MatchGroupingPlayer> rows);
}
