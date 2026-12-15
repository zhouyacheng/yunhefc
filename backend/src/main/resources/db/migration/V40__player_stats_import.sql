CREATE TABLE player_stats_import (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  team_id      BIGINT UNSIGNED NOT NULL COMMENT '球队ID',
  player_id    BIGINT UNSIGNED NOT NULL COMMENT '球员ID',
  season       CHAR(4)         NOT NULL COMMENT '赛季或 HIST（2024–2025 合并历史）',
  source       VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '导入批次标识',
  legacy_player_id VARCHAR(255)    NOT NULL COMMENT '旧系统球员ID;多个用逗号分隔',
  appearances  INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '导入出场次数',
  goals        INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '导入进球数（不含乌龙）',
  assists      INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '导入助攻数',
  imported_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '导入时间',
  created_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  updated_at   DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  is_deleted   TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除',
  PRIMARY KEY (id),
  UNIQUE KEY uk_stats_import_team_player_season_source (team_id, player_id, season, source),
  KEY idx_stats_import_team_source (team_id, source, season, player_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='球员统计导入基线';
