package com.yunhefc.settings.infrastructure;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunhefc.settings.domain.SystemSetting;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Map;

@Mapper
public interface SystemSettingMapper extends BaseMapper<SystemSetting> {

    /**
     * 按 (team_id, setting_key) 覆盖写入；Integer 落为 JSON 数字，String true/false 落为 JSON 布尔，
     * value_type 由调用方按批指定。
     */
    @Insert("""
            <script>
            INSERT INTO system_setting
                (team_id, setting_key, setting_value, value_type, updated_by, created_at, updated_at, is_deleted)
            VALUES
            <foreach collection="values" index="key" item="value" separator=",">
                (#{teamId}, #{key}, CAST(#{value} AS JSON), #{valueType}, #{updatedBy}, #{now}, #{now}, 0)
            </foreach>
            ON DUPLICATE KEY UPDATE
                setting_value = VALUES(setting_value),
                value_type = VALUES(value_type),
                updated_by = VALUES(updated_by),
                updated_at = VALUES(updated_at),
                is_deleted = 0
            </script>
            """)
    int upsertBatch(@Param("teamId") Long teamId, @Param("values") Map<String, Object> values,
                    @Param("valueType") String valueType,
                    @Param("updatedBy") Long updatedBy, @Param("now") LocalDateTime now);
}
