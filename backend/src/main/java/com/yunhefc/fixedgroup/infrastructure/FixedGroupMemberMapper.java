package com.yunhefc.fixedgroup.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.fixedgroup.domain.FixedGroupMember;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 季度固定小组成员 Mapper。
 */
@Mapper
public interface FixedGroupMemberMapper extends BaseMapper<FixedGroupMember> {

    @Select("""
            SELECT id, team_id, cycle_id, group_id, player_id, rank_no,
                   attendance_present, attendance_total, attendance_rate, star, win_rate,
                   goals, assists, position, secondary_position, third_position,
                   created_at, updated_at, is_deleted
            FROM fixed_group_member
            WHERE cycle_id = #{cycleId} AND is_deleted = 0
            ORDER BY rank_no
            """)
    List<FixedGroupMember> selectByCycleId(@Param("cycleId") Long cycleId);

    /**
     * 草稿重生成时物理替换成员行：唯一键不含 is_deleted，伪删除无法让同一球员重新落库。
     * 周期行不删除，已公示周期的成员行永久保留。
     */
    @Delete("DELETE FROM fixed_group_member WHERE cycle_id = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") Long cycleId);

    @Insert("""
            <script>
            INSERT INTO fixed_group_member
                (team_id, cycle_id, group_id, player_id, rank_no,
                 attendance_present, attendance_total, attendance_rate, star, win_rate,
                 goals, assists, position, secondary_position, third_position)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.teamId}, #{row.cycleId}, #{row.groupId}, #{row.playerId}, #{row.rankNo},
                 #{row.attendancePresent}, #{row.attendanceTotal}, #{row.attendanceRate}, #{row.star},
                 #{row.winRate}, #{row.goals}, #{row.assists}, #{row.position},
                 #{row.secondaryPosition}, #{row.thirdPosition})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<FixedGroupMember> rows);

    /** 调整/互换只改归属；显式写 NULL 才能把成员移入机动池。 */
    @Update("""
            UPDATE fixed_group_member
            SET group_id = #{groupId}
            WHERE cycle_id = #{cycleId} AND player_id = #{playerId} AND is_deleted = 0
            """)
    int updateGroupByPlayer(@Param("cycleId") Long cycleId,
                            @Param("playerId") Long playerId,
                            @Param("groupId") Long groupId);

    /**
     * 草稿调整先把全部成员归入机动池，再按组批量写入归属；
     * 避免逐人 UPDATE，同时天然覆盖“移入机动池”的清空语义。
     */
    @Update("""
            UPDATE fixed_group_member
            SET group_id = NULL
            WHERE cycle_id = #{cycleId} AND is_deleted = 0
            """)
    int clearGroups(@Param("cycleId") Long cycleId);

    @Update("""
            <script>
            UPDATE fixed_group_member
            SET group_id = #{groupId}
            WHERE cycle_id = #{cycleId} AND is_deleted = 0 AND player_id IN
            <foreach collection="playerIds" item="playerId" open="(" separator="," close=")">
                #{playerId}
            </foreach>
            </script>
            """)
    int assignGroup(@Param("cycleId") Long cycleId,
                    @Param("groupId") Long groupId,
                    @Param("playerIds") List<Long> playerIds);
}
