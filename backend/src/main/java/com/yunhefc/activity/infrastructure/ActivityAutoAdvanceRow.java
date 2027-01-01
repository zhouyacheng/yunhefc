package com.yunhefc.activity.infrastructure;

import lombok.Getter;
import lombok.Setter;

/** 自动流转候选投影：只带定位活动的字段，完整数据在事务内加锁重读。 */
@Getter
@Setter
public class ActivityAutoAdvanceRow {

    private Long id;
    private Long teamId;
}
