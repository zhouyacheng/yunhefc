package com.yunhefc.query.infrastructure;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface CooperationStatsMapper {

    @Select("""
            SELECT payload
            FROM cooperation_stats
            WHERE team_id = #{teamId} AND is_deleted = 0
            LIMIT 1
            """)
    String selectPayload(@Param("teamId") Long teamId);

    @Insert("""
            INSERT INTO cooperation_stats
                (team_id, payload, computed_at, is_deleted)
            VALUES
                (#{teamId}, CAST(#{payload} AS JSON), #{computedAt}, 0)
            ON DUPLICATE KEY UPDATE
                payload = VALUES(payload),
                computed_at = VALUES(computed_at),
                updated_at = CURRENT_TIMESTAMP(3),
                is_deleted = 0
            """)
    int upsert(@Param("teamId") Long teamId,
               @Param("payload") String payload,
               @Param("computedAt") LocalDateTime computedAt);
}
