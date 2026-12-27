package com.yunhefc.event.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.event.domain.EventHistory;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface EventHistoryMapper extends BaseMapper<EventHistory> {

    @Insert("""
            <script>
            INSERT INTO event_history (event_id, action, before_json, after_json,
                actor_user_id, request_id, created_at)
            VALUES
            <foreach collection="rows" item="row" separator=",">
                (#{row.eventId}, #{row.action}, #{row.beforeJson}, #{row.afterJson},
                 #{row.actorUserId}, #{row.requestId}, #{row.createdAt})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<EventHistory> rows);
}
