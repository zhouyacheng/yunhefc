-- 投票（M18，P-175）：三张业务表，DDL 与 scripts/sql/schema.sql 逐字一致（04 §5.37–§5.39）。
-- 业务表 36 -> 39，业务索引 80 -> 85；notification.type 列注释补 15-投票发布、16-投票取消。

CREATE TABLE vote (
  id           BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id      BIGINT UNSIGNED  NOT NULL COMMENT '球队ID',
  title        VARCHAR(64)      NOT NULL COMMENT '投票标题;去除首尾空白后1-64字符',
  description  VARCHAR(500)     NOT NULL DEFAULT '' COMMENT '描述;空字符串表示无描述',
  max_choices  TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '最多可选数;1-单选;N-最多选N项;不提供不限',
  deadline_at  DATETIME(3)      NOT NULL COMMENT '截止时间;到达即已结束',
  status       TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-进行中;1-已结束;2-已取消',
  created_by   BIGINT UNSIGNED  NOT NULL COMMENT '创建人用户ID(管理员)',
  version      INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '版本号;编辑/改截止/取消/删除乐观锁',
  created_at   DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at   DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted   TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  KEY idx_vote_team_created (team_id, created_at, id),
  KEY idx_vote_team_status_deadline (team_id, status, deadline_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='投票';

CREATE TABLE vote_option (
  id               BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  vote_id          BIGINT UNSIGNED  NOT NULL COMMENT '投票ID',
  label            VARCHAR(64)      NOT NULL COMMENT '选项文字;去除首尾空白后1-64字符',
  image_object_key VARCHAR(255)     NULL COMMENT '选项图OSS对象键;为空表示无图',
  sort_no          TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '排序号;0起连续,列表按此升序',
  created_at       DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at       DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted       TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  KEY idx_vote_option_vote (vote_id, sort_no, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='投票选项';

CREATE TABLE vote_selection (
  id         BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  vote_id    BIGINT UNSIGNED  NOT NULL COMMENT '投票ID',
  option_id  BIGINT UNSIGNED  NOT NULL COMMENT '选项ID',
  user_id    BIGINT UNSIGNED  NOT NULL COMMENT '投票用户ID(正式球员或管理员)',
  created_at DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除;伪删除不释放唯一键',
  PRIMARY KEY (id),
  UNIQUE KEY uk_vote_selection (vote_id, option_id, user_id),
  KEY idx_vote_selection_user (user_id, vote_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='投票选择';

ALTER TABLE notification
  MODIFY COLUMN type TINYINT UNSIGNED NOT NULL COMMENT '0-报名成功;1-候补递补;2-比赛创建;3-报名截止;4-名单锁定;5-比赛开始;6-比赛结束;7-比赛延期;8-比赛取消;9-角色变更;10-审核通过;11-注销;12-活动创建;13-活动取消;14-内容举报;15-投票发布;16-投票取消';
