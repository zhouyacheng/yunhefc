-- P-186（2026-12-06）：球员位置改为三个有序标量列。
-- position 保留为第一位置；新增第二/第三位置；旧 JSON 副位置数组回填后删除。
-- 表数 39、业务索引 85 不变；层级与互异由应用层校验。

ALTER TABLE player
  MODIFY COLUMN position TINYINT UNSIGNED NOT NULL
    COMMENT '第一位置;0-门将;1-后卫;2-中场;3-前锋',
  ADD COLUMN secondary_position TINYINT UNSIGNED NULL
    COMMENT '第二位置;0-门将;1-后卫;2-中场;3-前锋;NULL表示无' AFTER position,
  ADD COLUMN third_position TINYINT UNSIGNED NULL
    COMMENT '第三位置;0-门将;1-后卫;2-中场;3-前锋;NULL表示无;须先设置第二位置'
    AFTER secondary_position;

-- 只取旧 JSON 数组第一个元素：必须为整数 0–3 且不等于第一位置，否则 NULL。
-- SQL NULL / JSON null / 空数组 / 非数组 / 首元素越界或非整数 / 与第一位置相同 一律 NULL。
UPDATE player
SET secondary_position = CASE
      WHEN JSON_TYPE(secondary_positions) = 'ARRAY'
       AND JSON_TYPE(JSON_EXTRACT(secondary_positions, '$[0]')) IN ('INTEGER', 'UNSIGNED INTEGER')
       AND CAST(JSON_EXTRACT(secondary_positions, '$[0]') AS SIGNED) BETWEEN 0 AND 3
       AND CAST(JSON_EXTRACT(secondary_positions, '$[0]') AS SIGNED) <> position
      THEN CAST(CAST(JSON_EXTRACT(secondary_positions, '$[0]') AS SIGNED) AS UNSIGNED)
      ELSE NULL
    END
WHERE secondary_positions IS NOT NULL;

ALTER TABLE player DROP COLUMN secondary_positions;
