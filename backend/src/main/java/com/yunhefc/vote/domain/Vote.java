package com.yunhefc.vote.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 投票：独立投票域（M18），不挂比赛/活动；截止即终态，票数读时聚合不落列（04 §5.37）。
 */
@Getter
@Setter
@TableName("vote")
public class Vote {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private String title;
    private String description;
    private Integer maxChoices;
    private LocalDateTime deadlineAt;
    private VoteStatus status;
    private Integer version;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
