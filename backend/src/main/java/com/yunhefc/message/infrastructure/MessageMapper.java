package com.yunhefc.message.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.message.domain.Message;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 公共消息 Mapper（MSC-01~05）。
 */
@Mapper
public interface MessageMapper extends BaseMapper<Message> {

    @Select("""
            SELECT id, team_id, title, content, status, published_at,
                   created_by, updated_by, created_at, updated_at, is_deleted
            FROM message
            WHERE id = #{id} AND team_id = #{teamId} AND is_deleted = 0
            FOR UPDATE
            """)
    Message selectByIdForUpdate(@Param("id") Long id, @Param("teamId") Long teamId);
}
