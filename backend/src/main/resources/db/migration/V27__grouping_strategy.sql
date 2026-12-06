ALTER TABLE match_grouping
    ADD COLUMN strategy TINYINT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '分组策略;0-按球员星级均衡;1-按位置均衡' AFTER match_id;
