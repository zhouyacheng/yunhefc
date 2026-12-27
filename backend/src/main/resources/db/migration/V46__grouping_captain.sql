-- 队内分组队长（P-252）：每组至多一位队长，由管理员在分组页面可选指定。
ALTER TABLE match_grouping_player
  ADD COLUMN is_captain TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '是否队长;0-否;1-是' AFTER team;
