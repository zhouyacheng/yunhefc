package com.yunhefc.fixedgroup.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.fixedgroup.domain.FixedGroupCycle;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 季度固定小组周期 Mapper。
 */
@Mapper
public interface FixedGroupCycleMapper extends BaseMapper<FixedGroupCycle> {

    @Select("""
            SELECT id, team_id, quarter, stats_window_start, stats_window_end, status, seed,
                   roster_fingerprint, generated_by, generated_at, published_by, published_at,
                   created_at, updated_at, is_deleted
            FROM fixed_group_cycle
            WHERE team_id = #{teamId} AND quarter = #{quarter}
            LIMIT 1
            """)
    FixedGroupCycle selectByTeamAndQuarter(@Param("teamId") Long teamId,
                                           @Param("quarter") String quarter);

    /**
     * 当前读并锁定周期行：调整/公示/互换互相串行，避免状态与成员行并发不一致。
     */
    @Select("""
            SELECT id, team_id, quarter, stats_window_start, stats_window_end, status, seed,
                   roster_fingerprint, generated_by, generated_at, published_by, published_at,
                   created_at, updated_at, is_deleted
            FROM fixed_group_cycle
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
            FOR UPDATE
            """)
    FixedGroupCycle lockById(@Param("id") Long id, @Param("teamId") Long teamId);

    @Select("""
            SELECT id, team_id, quarter, stats_window_start, stats_window_end, status, seed,
                   roster_fingerprint, generated_by, generated_at, published_by, published_at,
                   created_at, updated_at, is_deleted
            FROM fixed_group_cycle
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
            """)
    FixedGroupCycle selectByIdAndTeam(@Param("id") Long id, @Param("teamId") Long teamId);

    /** C 端「当前」公示：按季度倒序取最新一条已公示周期。 */
    @Select("""
            SELECT id, team_id, quarter, stats_window_start, stats_window_end, status, seed,
                   roster_fingerprint, generated_by, generated_at, published_by, published_at,
                   created_at, updated_at, is_deleted
            FROM fixed_group_cycle
            WHERE team_id = #{teamId} AND status = 1 AND is_deleted = 0
            ORDER BY quarter DESC, id DESC
            LIMIT 1
            """)
    FixedGroupCycle selectLatestPublished(@Param("teamId") Long teamId);

    /** 指定季度的已公示周期；用于 B06 按比赛开赛日所在季度校验。 */
    @Select("""
            SELECT id, team_id, quarter, stats_window_start, stats_window_end, status, seed,
                   roster_fingerprint, generated_by, generated_at, published_by, published_at,
                   created_at, updated_at, is_deleted
            FROM fixed_group_cycle
            WHERE team_id = #{teamId} AND quarter = #{quarter} AND status = 1 AND is_deleted = 0
            """)
    FixedGroupCycle selectPublishedByQuarter(@Param("teamId") Long teamId,
                                             @Param("quarter") String quarter);

    /** 覆盖草稿：窗口、种子、指纹与生成人整体重写，公示字段保持为空。 */
    @Update("""
            UPDATE fixed_group_cycle
            SET stats_window_start = #{windowStart}, stats_window_end = #{windowEnd},
                seed = #{seed}, roster_fingerprint = #{fingerprint},
                generated_by = #{generatedBy}, generated_at = #{generatedAt},
                is_deleted = 0
            WHERE id = #{id} AND status = 0
            """)
    int overwriteDraft(@Param("id") Long id,
                       @Param("windowStart") LocalDate windowStart,
                       @Param("windowEnd") LocalDate windowEnd,
                       @Param("seed") Long seed,
                       @Param("fingerprint") String fingerprint,
                       @Param("generatedBy") Long generatedBy,
                       @Param("generatedAt") LocalDateTime generatedAt);

    /** 0→1 单向公示；条件更新命中 0 行表示已被并发公示。 */
    @Update("""
            UPDATE fixed_group_cycle
            SET status = 1, published_by = #{publishedBy}, published_at = #{publishedAt}
            WHERE id = #{id} AND status = 0 AND is_deleted = 0
            """)
    int publish(@Param("id") Long id,
                @Param("publishedBy") Long publishedBy,
                @Param("publishedAt") LocalDateTime publishedAt);
}
