package com.yunhefc.fixedgroup.application;

import com.yunhefc.fixedgroup.domain.FixedGroupRankedPlayer;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;

import java.util.List;

/**
 * 季度统计结果：窗口、实际使用的随机种子与排名序列；种子由调用方落库到周期。
 */
public record FixedGroupStatisticsResult(
        FixedGroupWindow window,
        long seed,
        List<FixedGroupRankedPlayer> ranking) {
}
