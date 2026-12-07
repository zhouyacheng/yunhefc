package com.yunhefc.fixedgroup.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.fixedgroup.domain.MatchGroupingFixedGroup;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 比赛分组侧别固定组 Mapper；随分组覆盖写与物理删除。
 */
@Mapper
public interface MatchGroupingFixedGroupMapper extends BaseMapper<MatchGroupingFixedGroup> {

    @Select("""
            SELECT id, team_id, grouping_id, side, fixed_group_id, created_at, updated_at, is_deleted
            FROM match_grouping_fixed_group
            WHERE team_id = #{teamId} AND grouping_id = #{groupingId} AND is_deleted = 0
            ORDER BY side, fixed_group_id
            """)
    List<MatchGroupingFixedGroup> selectByGroupingId(@Param("teamId") Long teamId,
                                                     @Param("groupingId") Long groupingId);

    @Select("""
            <script>
            SELECT id, team_id, grouping_id, side, fixed_group_id, created_at, updated_at, is_deleted
            FROM match_grouping_fixed_group
            WHERE team_id = #{teamId} AND is_deleted = 0 AND fixed_group_id IN
            <foreach collection="fixedGroupIds" item="fixedGroupId" open="(" separator="," close=")">
                #{fixedGroupId}
            </foreach>
            </script>
            """)
    List<MatchGroupingFixedGroup> selectByFixedGroupIds(
            @Param("teamId") Long teamId,
            @Param("fixedGroupIds") Collection<Long> fixedGroupIds);

    @Insert("""
            <script>
            INSERT INTO match_grouping_fixed_group (team_id, grouping_id, side, fixed_group_id)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.teamId}, #{row.groupingId}, #{row.side}, #{row.fixedGroupId})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<MatchGroupingFixedGroup> rows);

    @Delete("DELETE FROM match_grouping_fixed_group WHERE grouping_id = #{groupingId}")
    int deleteByGroupingId(@Param("groupingId") Long groupingId);
}
