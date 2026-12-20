package com.yunhefc.stats.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 旧系统迁移的排行榜基线；不参与实时汇总，只在排行榜读取时叠加。
 */
@Getter
@Setter
@TableName("player_stats_import")
public class PlayerStatsImport {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private Long playerId;
    private String season;
    private String source;
    private String legacyPlayerId;
    private Integer appearances;
    private Integer goals;
    private Integer assists;
    private LocalDateTime importedAt;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
