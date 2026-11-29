package com.yunhefc.vote.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 投票选择：一人一选项一行；改票整批替换行复用、不留改票史（04 §5.39）。
 */
@Getter
@Setter
@TableName("vote_selection")
public class VoteSelection {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long voteId;
    private Long optionId;
    private Long userId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
