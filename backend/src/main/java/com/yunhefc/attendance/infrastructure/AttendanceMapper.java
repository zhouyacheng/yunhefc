package com.yunhefc.attendance.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.attendance.domain.Attendance;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface AttendanceMapper extends BaseMapper<Attendance> {

    // 唯一键不区分伪删除：冲突时定位的正是这条伪删除行。
    @Select("""
            SELECT id, match_id, player_id, status, source, recorded_by, recorded_at, is_deleted
            FROM attendance
            WHERE match_id = #{matchId} AND player_id = #{playerId}
            FOR UPDATE
            """)
    Attendance selectIncludingDeletedForUpdate(@Param("matchId") Long matchId,
                                               @Param("playerId") Long playerId);

    // 复活伪删除的考勤：仅持久化实体已重置的字段，WHERE 限定仍为伪删除的行。
    @Update("""
            UPDATE attendance
            SET is_deleted = #{row.isDeleted}, status = #{row.status}, source = #{row.source},
                recorded_by = #{row.recordedBy,jdbcType=BIGINT},
                recorded_at = #{row.recordedAt}
            WHERE id = #{row.id} AND is_deleted = 1
            """)
    int markRevived(@Param("row") Attendance row);

    // 含伪删除行：比赛删除级联残留的考勤视为已有记录，缺勤补记不再重复尝试。
    @Select("""
            SELECT player_id
            FROM attendance
            WHERE match_id = #{matchId}
            """)
    List<Long> selectPlayerIdsByMatch(@Param("matchId") Long matchId);

    @Select("""
            <script>
            SELECT id, match_id, player_id, status, source, recorded_at
            FROM attendance
            WHERE is_deleted = 0 AND match_id IN
            <foreach collection="matchIds" item="matchId" open="(" separator="," close=")">
                #{matchId}
            </foreach>
            </script>
            """)
    List<Attendance> selectByMatchIds(@Param("matchIds") Collection<Long> matchIds);

    /**
     * 批量补记缺勤；ON DUPLICATE KEY 保证并发/重复执行不覆盖已有记录。
     */
    int insertAbsences(@Param("matchId") Long matchId,
                       @Param("playerIds") Collection<Long> playerIds,
                       @Param("status") int status,
                       @Param("source") int source,
                       @Param("recordedAt") LocalDateTime recordedAt);
}
