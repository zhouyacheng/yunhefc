-- 季度固定小组（M20，P-191）：五张业务表与 8 条索引，DDL 与 scripts/sql/schema.sql 逐字一致（04 §5.41–§5.45）。
-- 业务表 40 -> 45，业务索引 86 -> 94；match_grouping.strategy 注释扩为 0/1/2，notification.type 注释续 17。

CREATE TABLE fixed_group_cycle (
  id                  BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id             BIGINT UNSIGNED  NOT NULL COMMENT '球队ID',
  quarter             CHAR(6)          NOT NULL COMMENT '季度标识;四位年份+Q+1位季度,如2027Q1',
  stats_window_start  DATE             NOT NULL COMMENT '统计窗口起(含);自然季度季初',
  stats_window_end    DATE             NOT NULL COMMENT '统计窗口止(含);季度前一个月15日统计日',
  status              TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-草稿;1-已公示',
  seed                BIGINT           NOT NULL COMMENT '生成随机种子(并列抽签与算法噪声)',
  roster_fingerprint  CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '生成时名单指纹(正式ACTIVE球员ID排序后的SHA-256)',
  generated_by        BIGINT UNSIGNED  NULL COMMENT '生成人用户ID;定时任务为空',
  generated_at        DATETIME(3)      NOT NULL COMMENT '生成时间',
  published_by        BIGINT UNSIGNED  NULL COMMENT '公示人用户ID',
  published_at        DATETIME(3)      NULL COMMENT '公示时间',
  created_at          DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at          DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted          TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_fixed_group_cycle_team_quarter (team_id, quarter),
  KEY idx_fixed_group_cycle_team_status_quarter (team_id, status, quarter)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='季度固定小组周期';

CREATE TABLE fixed_group (
  id          BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id     BIGINT UNSIGNED  NOT NULL COMMENT '球队ID',
  cycle_id    BIGINT UNSIGNED  NOT NULL COMMENT '季度周期ID',
  group_no    TINYINT UNSIGNED NOT NULL COMMENT '组号;1-8,展示为一组…八组',
  name        VARCHAR(8)       NOT NULL COMMENT '组名;由组号派生(一组…八组)',
  created_at  DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at  DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted  TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_fixed_group_cycle_group_no (cycle_id, group_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='季度固定组';

CREATE TABLE fixed_group_member (
  id                  BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id             BIGINT UNSIGNED  NOT NULL COMMENT '球队ID',
  cycle_id            BIGINT UNSIGNED  NOT NULL COMMENT '季度周期ID',
  group_id            BIGINT UNSIGNED  NULL COMMENT '固定组ID;为空表示机动池',
  player_id           BIGINT UNSIGNED  NOT NULL COMMENT '球员ID(正式且ACTIVE快照)',
  rank_no             INT UNSIGNED     NOT NULL COMMENT '周期内排序名次;从1起',
  attendance_present  INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '窗口出勤次数(PRESENT+TEMP_PRESENT)',
  attendance_total    INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '窗口在册期间可统计的比赛数',
  attendance_rate     DECIMAL(5, 4)    NOT NULL DEFAULT 0.0000 COMMENT '出勤率;present/total,total为0时为0',
  star                DECIMAL(3, 2)    NOT NULL COMMENT '生成时球员星级快照',
  win_rate            DECIMAL(5, 4)    NULL COMMENT '窗口队内赛胜率;无队内赛出场为空,排序按0处理',
  goals               INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '窗口进球数(乌龙不计)',
  assists             INT UNSIGNED     NOT NULL DEFAULT 0 COMMENT '窗口助攻数',
  position            TINYINT UNSIGNED NOT NULL COMMENT '生成时第一位置快照;0-门将;1-后卫;2-中场;3-前锋',
  secondary_position  TINYINT UNSIGNED NULL COMMENT '生成时第二位置快照;0-门将;1-后卫;2-中场;3-前锋;可空',
  third_position      TINYINT UNSIGNED NULL COMMENT '生成时第三位置快照;0-门将;1-后卫;2-中场;3-前锋;可空',
  created_at          DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at          DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted          TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_fixed_group_member_cycle_player (cycle_id, player_id),
  KEY idx_fixed_group_member_cycle_group (cycle_id, group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='季度固定小组成员';

CREATE TABLE fixed_group_swap (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id        BIGINT UNSIGNED NOT NULL COMMENT '球队ID',
  cycle_id       BIGINT UNSIGNED NOT NULL COMMENT '季度周期ID',
  out_group_id   BIGINT UNSIGNED NOT NULL COMMENT '换出球员所属固定组ID',
  in_group_id    BIGINT UNSIGNED NOT NULL COMMENT '换入球员所属固定组ID',
  out_player_id  BIGINT UNSIGNED NOT NULL COMMENT '换出球员ID',
  in_player_id   BIGINT UNSIGNED NOT NULL COMMENT '换入球员ID',
  operated_by    BIGINT UNSIGNED NOT NULL COMMENT '操作管理员用户ID',
  operated_at    DATETIME(3)     NOT NULL COMMENT '操作时间',
  created_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at     DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted     TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  KEY idx_fixed_group_swap_cycle_groups (cycle_id, out_group_id, in_group_id, operated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='固定小组等额互换留痕';

CREATE TABLE match_grouping_fixed_group (
  id             BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id        BIGINT UNSIGNED  NOT NULL COMMENT '球队ID',
  grouping_id    BIGINT UNSIGNED  NOT NULL COMMENT '本场分组主行ID',
  side           TINYINT UNSIGNED NOT NULL COMMENT '0-A/橙队;1-B/兰队',
  fixed_group_id BIGINT UNSIGNED  NOT NULL COMMENT '该侧使用的固定组ID',
  created_at     DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at     DATETIME(3)      NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted     TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_match_grouping_fixed_group (grouping_id, side, fixed_group_id),
  KEY idx_match_grouping_fixed_group_fixed_group (fixed_group_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='比赛分组侧别固定组';

ALTER TABLE match_grouping
    MODIFY COLUMN strategy TINYINT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '分组策略;0-按球员星级均衡;1-按位置均衡;2-按固定小组';

ALTER TABLE notification
    MODIFY COLUMN type TINYINT UNSIGNED NOT NULL
        COMMENT '0-报名成功;1-候补递补;2-比赛创建;3-报名截止;4-名单锁定;5-比赛开始;6-比赛结束;7-比赛延期;8-比赛取消;9-角色变更;10-审核通过;11-注销;12-活动创建;13-活动取消;14-内容举报;15-投票发布;16-投票取消;17-固定小组公示';
