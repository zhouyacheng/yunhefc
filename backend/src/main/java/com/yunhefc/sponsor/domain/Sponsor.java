package com.yunhefc.sponsor.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 赞助商：公开赞助墙条目（M19），独立域，不挂比赛/活动；仅伪删除（04 §5.40、P-187）。
 */
@Getter
@Setter
@TableName("sponsor")
public class Sponsor {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long teamId;
    private String name;
    private SponsorTier tier;
    private String logoObjectKey;
    private String description;
    private Integer sortOrder;
    private Long createdBy;
    private Long updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @TableLogic
    private Integer isDeleted;
}
