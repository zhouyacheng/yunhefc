package com.yunhefc.event.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.event.domain.MatchEvent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface MatchEventMapper extends BaseMapper<MatchEvent> {

    /**
     * 时间线：半场升序 → 分钟升序 → 同分钟进球优先 → id 升序。
     * 软删除需同时满足 is_deleted=0 与 deleted_at 为空。
     */
    @Select("""
            SELECT id, match_id, team, type, player_id, assist_player_id, in_player_id,
                   out_player_id, minute, half, penalty, created_by, created_at, updated_by,
                   updated_at, deleted_at, deleted_by, version, is_deleted
            FROM match_event
            WHERE match_id = #{matchId} AND is_deleted = 0 AND deleted_at IS NULL
            ORDER BY half ASC, minute ASC,
                     CASE WHEN type IN (0, 1) THEN 0 ELSE 1 END ASC,
                     id ASC
            """)
    List<MatchEvent> selectTimeline(@Param("matchId") Long matchId);

    @Select("""
            <script>
            SELECT id, match_id, team, type
            FROM match_event
            WHERE is_deleted = 0 AND deleted_at IS NULL
              AND type IN (0, 1)
              AND match_id IN
            <foreach collection="matchIds" item="matchId" open="(" separator="," close=")">
                #{matchId}
            </foreach>
            </script>
            """)
    List<MatchEvent> selectScoringByMatchIds(@Param("matchIds") Collection<Long> matchIds);

    @Select("""
            <script>
            SELECT id, match_id, type, player_id, assist_player_id
            FROM match_event
            WHERE is_deleted = 0 AND deleted_at IS NULL AND match_id IN
            <foreach collection="matchIds" item="matchId" open="(" separator="," close=")">
                #{matchId}
            </foreach>
            </script>
            """)
    List<MatchEvent> selectStatsEvents(@Param("matchIds") Collection<Long> matchIds);

    // 伪删除保留原记录：同时写 is_deleted、deleted_at、deleted_by，并按 version 乐观锁收敛并发。
    @Update("""
            UPDATE match_event
            SET is_deleted = 1, deleted_at = #{now}, deleted_by = #{userId},
                updated_by = #{userId}, updated_at = #{now}, version = version + 1
            WHERE id = #{id} AND version = #{version} AND is_deleted = 0 AND deleted_at IS NULL
            """)
    int softDelete(@Param("id") Long id, @Param("version") int version,
                   @Param("userId") Long userId, @Param("now") LocalDateTime now);

    /**
     * 已结束比赛移除球员时清理其相关事件（P-254）：球员作为主球员/换上/换下或助攻人。
     */
    @Select("""
            SELECT id, match_id, team, type, player_id, assist_player_id, in_player_id,
                   out_player_id, minute, half, penalty, created_by, created_at, updated_by,
                   updated_at, deleted_at, deleted_by, version, is_deleted
            FROM match_event
            WHERE match_id = #{matchId} AND is_deleted = 0 AND deleted_at IS NULL
              AND (player_id = #{playerId} OR assist_player_id = #{playerId}
                   OR in_player_id = #{playerId} OR out_player_id = #{playerId})
            ORDER BY id
            """)
    List<MatchEvent> selectByPlayerInMatch(@Param("matchId") Long matchId,
                                           @Param("playerId") Long playerId);

    // 球员仅作为助攻人时清空助攻字段，保留进球事件与主球员数据；按 (id, version) 行级乐观锁整批更新。
    @Update("""
            <script>
            UPDATE match_event
            SET assist_player_id = NULL, updated_by = #{userId}, updated_at = #{now},
                version = version + 1
            WHERE is_deleted = 0 AND deleted_at IS NULL AND assist_player_id = #{playerId}
              AND (id, version) IN
            <foreach collection="events" item="event" open="(" separator="," close=")">
                (#{event.id}, #{event.version})
            </foreach>
            </script>
            """)
    int clearAssistBatch(@Param("events") List<MatchEvent> events,
                         @Param("playerId") Long playerId,
                         @Param("userId") Long userId, @Param("now") LocalDateTime now);

    // P-254 批量软删除：按 (id, version) 行级乐观锁整批更新，调用方持有比赛行锁。
    @Update("""
            <script>
            UPDATE match_event
            SET is_deleted = 1, deleted_at = #{now}, deleted_by = #{userId},
                updated_by = #{userId}, updated_at = #{now}, version = version + 1
            WHERE is_deleted = 0 AND deleted_at IS NULL
              AND (id, version) IN
            <foreach collection="events" item="event" open="(" separator="," close=")">
                (#{event.id}, #{event.version})
            </foreach>
            </script>
            """)
    int softDeleteBatch(@Param("events") List<MatchEvent> events,
                        @Param("userId") Long userId, @Param("now") LocalDateTime now);
}
