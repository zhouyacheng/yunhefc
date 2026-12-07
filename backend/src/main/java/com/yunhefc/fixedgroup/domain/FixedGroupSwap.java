package com.yunhefc.fixedgroup.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 等额互换留痕：公示后两个不同固定组各出一人交换 {@code groupId}，不动机动池（04 §5.44、P-191）。
 */
@Getter
@Setter
@TableName("fixed_group_swap")
public class FixedGroupSwap {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private Long cycleId;
    private Long outGroupId;
    private Long inGroupId;
    private Long outPlayerId;
    private Long inPlayerId;
    private Long operatedBy;
    private LocalDateTime operatedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
