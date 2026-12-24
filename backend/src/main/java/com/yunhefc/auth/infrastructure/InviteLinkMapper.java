package com.yunhefc.auth.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.auth.domain.InviteLink;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface InviteLinkMapper extends BaseMapper<InviteLink> {

    @Select("""
            SELECT id, team_id, type, token_hash, match_id, activity_id, inviter_user_id, expires_at,
                   max_uses, used_count, status, revoked_at, created_at, updated_at, is_deleted
            FROM invite_link
            WHERE token_hash = #{tokenHash} AND is_deleted = 0
            LIMIT 1
            """)
    InviteLink findByTokenHash(@Param("tokenHash") String tokenHash);

    @Select("""
            SELECT id, team_id, type, token_hash, match_id, activity_id, inviter_user_id, expires_at,
                   max_uses, used_count, status, revoked_at, created_at, updated_at, is_deleted
            FROM invite_link
            WHERE token_hash = #{tokenHash} AND is_deleted = 0
            LIMIT 1
            FOR UPDATE
            """)
    InviteLink findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Select("""
            SELECT id, team_id, type, token_hash, match_id, activity_id, inviter_user_id, expires_at,
                   max_uses, used_count, status, revoked_at, created_at, updated_at, is_deleted
            FROM invite_link
            WHERE id = #{id} AND is_deleted = 0
            LIMIT 1
            FOR UPDATE
            """)
    InviteLink findByIdForUpdate(@Param("id") Long id);

    @Update("""
            UPDATE invite_link
            SET used_count = used_count + 1
            WHERE id = #{id} AND is_deleted = 0
              AND status = 0 AND expires_at > #{now}
              AND (max_uses IS NULL OR used_count < max_uses)
            """)
    int incrementUsedCount(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE invite_link
            SET status = 1, revoked_at = #{now}
            WHERE id = #{id} AND is_deleted = 0 AND status <> 1
            """)
    int revoke(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE invite_link
            SET status = 1, revoked_at = #{now}
            WHERE team_id = #{teamId} AND match_id = #{matchId}
              AND status = 0 AND is_deleted = 0
            """)
    int revokeActiveForMatch(@Param("teamId") Long teamId,
                             @Param("matchId") Long matchId,
                             @Param("now") LocalDateTime now);

    @Update("""
            UPDATE invite_link
            SET status = 1, revoked_at = #{now}
            WHERE team_id = #{teamId} AND activity_id = #{activityId}
              AND status = 0 AND is_deleted = 0
            """)
    int revokeActiveForActivity(@Param("teamId") Long teamId,
                                @Param("activityId") Long activityId,
                                @Param("now") LocalDateTime now);

    @Select("""
            SELECT id, team_id
            FROM invite_link
            WHERE status = 0 AND expires_at < #{now} AND is_deleted = 0
            """)
    List<InviteLink> findOverdue(@Param("now") LocalDateTime now);

    @Update("""
            UPDATE invite_link
            SET status = 2
            WHERE id = #{id} AND status = 0 AND is_deleted = 0
            """)
    int expire(@Param("id") Long id);

    /**
     * 保留任务用：失效满保留期的邀请 ID；自定义 SQL 物理删除，不走 @TableLogic。
     */
    @Select("""
            SELECT id FROM invite_link
            WHERE (status = 2 AND expires_at < #{cutoff})
               OR (status = 1 AND revoked_at < #{cutoff})
            ORDER BY id
            LIMIT #{limit}
            """)
    List<Long> findPurgeableIds(@Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);

    @Delete("""
            <script>
            DELETE FROM invite_link WHERE id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int deleteByIds(@Param("ids") List<Long> ids);
}
