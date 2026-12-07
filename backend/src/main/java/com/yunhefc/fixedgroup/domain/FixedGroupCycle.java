package com.yunhefc.fixedgroup.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 季度固定小组周期：按球队+季度唯一，保留历史不删除；公示即锁定（04 §5.41、P-191）。
 */
@Getter
@Setter
@TableName("fixed_group_cycle")
public class FixedGroupCycle {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private String quarter;
    private LocalDate statsWindowStart;
    private LocalDate statsWindowEnd;
    private FixedGroupCycleStatus status;
    private Long seed;
    private String rosterFingerprint;
    private Long generatedBy;
    private LocalDateTime generatedAt;
    private Long publishedBy;
    private LocalDateTime publishedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
