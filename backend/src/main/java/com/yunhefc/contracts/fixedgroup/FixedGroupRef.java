package com.yunhefc.contracts.fixedgroup;

/**
 * 固定组引用：比赛分组侧别映射与响应展示只依赖 ID、组号与组名。
 */
public record FixedGroupRef(Long id, int groupNo, String name) {
}
