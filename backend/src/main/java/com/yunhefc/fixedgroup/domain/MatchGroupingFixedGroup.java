package com.yunhefc.fixedgroup.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 比赛分组的侧别固定组映射：仅策略 2 写入，供 C03/MP04 展示与 B06 组对历史（04 §5.45、P-191）。
 * 随分组覆盖写与物理删除，不使用 @TableLogic，避免伪删除阻塞同一侧别固定组的重新写入。
 */
@Getter
@Setter
@TableName("match_grouping_fixed_group")
public class MatchGroupingFixedGroup {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private Long groupingId;
    private Integer side;
    private Long fixedGroupId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer isDeleted;
}
