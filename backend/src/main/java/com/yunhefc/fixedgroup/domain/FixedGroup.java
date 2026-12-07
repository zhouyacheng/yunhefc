package com.yunhefc.fixedgroup.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 季度固定组：组号 1–8 连续，组名由组号派生（04 §5.42、P-191）。
 */
@Getter
@Setter
@TableName("fixed_group")
public class FixedGroup {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private Long cycleId;
    private Integer groupNo;
    private String name;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
