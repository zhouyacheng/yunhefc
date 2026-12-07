package com.yunhefc.fixedgroup.domain;

/**
 * 排名结果：{@code rankNo} 从 1 起连续。
 */
public record FixedGroupRankedPlayer(int rankNo, FixedGroupPlayerStat player) {
}
