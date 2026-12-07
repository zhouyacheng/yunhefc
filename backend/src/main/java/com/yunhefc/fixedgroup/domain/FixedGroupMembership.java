package com.yunhefc.fixedgroup.domain;

/**
 * 固定小组成员归属：{@code groupNo} 为固定组组号，机动池不参与位置告警。
 */
public record FixedGroupMembership(int groupNo, Long playerId) {
}
