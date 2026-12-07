package com.yunhefc.fixedgroup.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.fixedgroup.domain.FixedGroup;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 季度固定组 Mapper。
 */
@Mapper
public interface FixedGroupMapper extends BaseMapper<FixedGroup> {

    @Select("""
            SELECT id, team_id, cycle_id, group_no, name, created_at, updated_at, is_deleted
            FROM fixed_group
            WHERE cycle_id = #{cycleId} AND is_deleted = 0
            ORDER BY group_no
            """)
    List<FixedGroup> selectByCycleId(@Param("cycleId") Long cycleId);

    @Select("""
            <script>
            SELECT id, team_id, cycle_id, group_no, name, created_at, updated_at, is_deleted
            FROM fixed_group
            WHERE team_id = #{teamId} AND is_deleted = 0 AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">
                #{id}
            </foreach>
            ORDER BY group_no
            </script>
            """)
    List<FixedGroup> selectRowsByIds(@Param("teamId") Long teamId,
                                     @Param("ids") Collection<Long> ids);

    @Insert("""
            <script>
            INSERT INTO fixed_group (team_id, cycle_id, group_no, name)
            VALUES
            <foreach collection="groups" item="group" separator=",">
                (#{group.teamId}, #{group.cycleId}, #{group.groupNo}, #{group.name})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("groups") List<FixedGroup> groups);

    /**
     * 草稿重生成/调整时物理替换固定组行；周期不删除，组行的唯一键随替换释放。
     */
    @Delete("DELETE FROM fixed_group WHERE cycle_id = #{cycleId}")
    int deleteByCycleId(@Param("cycleId") Long cycleId);
}
