CREATE TABLE message (
  id           BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id      BIGINT UNSIGNED  NOT NULL COMMENT '球队ID',
  title        VARCHAR(128)     NOT NULL COMMENT '消息标题;去除首尾空白后1-128字符',
  content      VARCHAR(2000)    NOT NULL COMMENT '消息正文;去除首尾空白后1-2000字符',
  status       TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-草稿;1-已发布;2-已下架',
  published_at DATETIME(3)      NULL COMMENT '最近发布时间;发布时写入,下架保留',
  created_by   BIGINT UNSIGNED  NOT NULL COMMENT '创建人用户ID(管理员)',
  updated_by   BIGINT UNSIGNED  NOT NULL COMMENT '最后修改人用户ID(管理员)',
  created_at   DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at   DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted   TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  KEY idx_message_active (team_id, status, published_at, id),
  KEY idx_message_admin (team_id, status, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='公共消息';
