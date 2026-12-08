-- P-197（2026-12-08）：球员备注为可选公开文本，最长 200 字。
-- 仅新增列，表数 45 与业务索引 94 不变；NULL 表示无备注。

ALTER TABLE player
  ADD COLUMN remark VARCHAR(200) NULL COMMENT '备注' AFTER region;
