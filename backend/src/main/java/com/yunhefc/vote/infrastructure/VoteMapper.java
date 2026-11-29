package com.yunhefc.vote.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.vote.domain.Vote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface VoteMapper extends BaseMapper<Vote> {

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
