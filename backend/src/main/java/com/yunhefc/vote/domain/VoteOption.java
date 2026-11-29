package com.yunhefc.vote.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 投票选项：每投票 2–10 个；发布后不可增删，选项图完全只读（04 §5.38）。
 */
@Getter
@Setter
@TableName("vote_option")
public class VoteOption {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long voteId;
    private String label;
    private String imageObjectKey;
    private Integer sortNo;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
