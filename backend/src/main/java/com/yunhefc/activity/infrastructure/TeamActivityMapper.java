package com.yunhefc.activity.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.activity.domain.TeamActivity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

@Mapper
public interface TeamActivityMapper extends BaseMapper<TeamActivity> {

    /**
     * 当前读并锁定活动行：管理员编辑/状态流转互相串行，且 0 行更新后的重读不受
     * REPEATABLE READ 快照影响。
     */
    @Select("""
            SELECT id, team_id, title, type, start_at, end_at, signup_deadline, capacity,
                   family_allowed, cost_per_person, location, description, status,
                   cancel_reason, version, created_by, created_at, updated_at, is_deleted
            FROM team_activity
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
            FOR UPDATE
            """)
    TeamActivity selectByIdForUpdate(@Param("id") Long id, @Param("teamId") Long teamId);

    /**
     * 共享锁读取活动：本人取消/管理员移除与状态流转（FOR UPDATE）串行，
     * 防止活动进入终态后仍落取消/移除写。
     */
    @Select("""
            SELECT id, team_id, title, type, start_at, end_at, signup_deadline, capacity,
                   family_allowed, cost_per_person, location, description, status,
                   cancel_reason, version, created_by, created_at, updated_at, is_deleted
            FROM team_activity
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
            FOR SHARE
            """)
    TeamActivity selectByIdForShare(@Param("id") Long id, @Param("teamId") Long teamId);

    /**
     * 含伪删除活动的展示读取：活动删除后邀请失效票根仍需保留活动标题、时间、类型与地点。
     */
    default List<TeamActivity> selectByIdsIncludingDeleted(Long teamId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return selectByIdsIncludingDeletedRows(teamId, ids);
    }

    @Select("""
            <script>
            SELECT id, team_id, title, type, start_at, end_at, signup_deadline, capacity,
                   family_allowed, cost_per_person, location, description, status,
                   cancel_reason, version, created_by, created_at, updated_at, is_deleted
            FROM team_activity
            WHERE team_id = #{teamId} AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<TeamActivity> selectByIdsIncludingDeletedRows(@Param("teamId") Long teamId,
                                                       @Param("ids") Collection<Long> ids);

    /**
     * 仅未删除活动的批量展示读取（管理端列表）。
     */
    default List<TeamActivity> selectActiveByIds(Long teamId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return selectActiveByIdsRows(teamId, ids);
    }

    @Select("""
            <script>
            SELECT id, team_id, title, type, start_at, end_at, signup_deadline, capacity,
                   family_allowed, cost_per_person, location, description, status,
                   cancel_reason, version, created_by, created_at, updated_at, is_deleted
            FROM team_activity
            WHERE team_id = #{teamId} AND is_deleted = 0 AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<TeamActivity> selectActiveByIdsRows(@Param("teamId") Long teamId,
                                             @Param("ids") Collection<Long> ids);

    // 候选为未删除的报名中/报名截止活动；是否到达时间边界由领域层在锁行后统一判定，不写在 SQL。
    @Select("""
            SELECT id, team_id
            FROM team_activity
            WHERE is_deleted = 0 AND status IN (#{openStatus}, #{closedStatus})
            """)
    List<ActivityAutoAdvanceRow> selectAutoAdvanceCandidates(
            @Param("openStatus") int openStatus, @Param("closedStatus") int closedStatus);

    // 按主键 + 当前状态 + 版本条件更新：任务重复执行或与他人并发修改时不产生副作用。
    @Update("""
            UPDATE team_activity
            SET status = #{target}, version = version + 1
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
              AND status = #{current} AND version = #{version}
            """)
    int advanceStatus(@Param("id") Long id, @Param("teamId") Long teamId,
                      @Param("current") int current, @Param("target") int target,
                      @Param("version") int version);
}
