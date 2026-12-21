-- 相互配合（助攻）统计快照：每队一行 JSON 快照，由定时任务每 5 分钟重算并刷新 Redis 缓存（COOP-01）。
CREATE TABLE cooperation_stats (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id      BIGINT UNSIGNED NOT NULL COMMENT '球队ID',
  payload      JSON            NOT NULL COMMENT '相互配合统计快照JSON（players/cells/topPairs/totalAssists/guestInvolvedAssists）',
  computed_at  DATETIME(3)     NOT NULL COMMENT '最近计算时间',
  updated_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  is_deleted   TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_cooperation_stats_team (team_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='相互配合统计快照';
