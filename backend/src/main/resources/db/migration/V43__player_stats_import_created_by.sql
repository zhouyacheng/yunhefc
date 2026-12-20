-- 历史排行榜导入数据记录创建人（B19 / STA-04~07）。
-- 存量导入行 created_by 保持 NULL，管理端显示为「—」。
ALTER TABLE player_stats_import
  ADD COLUMN created_by BIGINT UNSIGNED NULL COMMENT '创建人用户ID;存量数据为空' AFTER imported_at;
