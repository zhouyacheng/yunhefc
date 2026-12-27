package com.yunhefc.grouping.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 分组成员行；生成时按分组整体物理替换。
 */
@Getter
@Setter
@TableName("match_grouping_player")
public class MatchGroupingPlayer {

    /** 是否队长：0-否；1-是（每组至多一位，P-252）。 */
    public static final int NOT_CAPTAIN = 0;
    public static final int CAPTAIN = 1;

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long groupingId;
    private Long playerId;
    private Integer team;
    private Integer isCaptain;
    private BigDecimal manualScore;
    private BigDecimal autoScore;
    private BigDecimal finalScore;
    private LocalDateTime createdAt;
    private Integer isDeleted;
}
