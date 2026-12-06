-- 赞助（M19，P-187）：一张业务表，DDL 与 scripts/sql/schema.sql 逐字一致（04 §5.40）。
-- 业务表 39 -> 40，业务索引 85 -> 86；不新增通知类型与错误码。

CREATE TABLE sponsor (
  id              BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id         BIGINT UNSIGNED  NOT NULL COMMENT '球队ID',
  name            VARCHAR(50)      NOT NULL COMMENT '赞助商名称;去除首尾空白后1-50字符',
  tier            TINYINT UNSIGNED NOT NULL COMMENT '0-白金赞助;1-黄金赞助;2-特别支持',
  logo_object_key VARCHAR(255)     NOT NULL COMMENT 'Logo OSS对象键',
  description     VARCHAR(500)     NOT NULL DEFAULT '' COMMENT '简介;空字符串表示无简介',
  sort_order      INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '组内排序号;同级内按此升序',
  created_by      BIGINT UNSIGNED  NOT NULL COMMENT '创建人用户ID(管理员)',
  updated_by      BIGINT UNSIGNED  NOT NULL COMMENT '最后修改人用户ID(管理员)',
  created_at      DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at      DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted      TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  KEY idx_sponsor_team_tier_sort (team_id, tier, sort_order, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='赞助商';
