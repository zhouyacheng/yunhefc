package com.yunhefc.vote.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.vote.domain.Vote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface VoteMapper extends BaseMapper<Vote> {

    /**
     * 当前读并锁定投票行：投票/改票/撤票与管理端编辑/取消/删除互相串行，
     * 截止自动终态任务（条件更新）提交后写侧必然看到终态（仿 {@code TeamActivityMapper}）。
     */
    @Select("""
            SELECT id, team_id, title, description, max_choices, deadline_at, status,
                   created_by, version, created_at, updated_at, is_deleted
            FROM vote
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
            FOR UPDATE
            """)
    Vote selectByIdForUpdate(@Param("id") Long id, @Param("teamId") Long teamId);

    /**
     * 截止自动终态：条件更新 `status=进行中 AND deadline_at<=now` 置已结束。
     * 重复执行命中 0 行即幂等；version 递增使并发的编辑/取消按乐观锁失败（04 §5.37）。
     */
    @Update("""
            UPDATE vote
            SET status = #{target}, version = version + 1
            WHERE is_deleted = 0 AND status = #{current} AND deadline_at <= #{now}
            """)
    int closeExpired(@Param("current") int current, @Param("target") int target,
                     @Param("now") LocalDateTime now);
}
