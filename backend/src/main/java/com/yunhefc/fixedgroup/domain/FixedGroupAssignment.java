package com.yunhefc.fixedgroup.domain;

import java.util.List;

/**
 * 草稿调整的一行：组号与组内球员（应用层已做 1–N 连续校验）。
 */
public record FixedGroupAssignment(int groupNo, List<Long> playerIds) {
}
