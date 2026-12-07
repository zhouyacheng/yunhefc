package com.yunhefc.contracts.fixedgroup;

/**
 * 周期成员快照：供比赛分组按固定小组选人与自动补位读取；四项统计不进入比赛分组。
 *
 * @param playerId         球员 ID
 * @param rankNo           周期内排名，从 1 起；补位并列时按排名先后
 * @param position         生成时第一位置快照
 * @param secondaryPosition 生成时第二位置快照，可空
 * @param thirdPosition    生成时第三位置快照，可空
 */
public record FixedGroupCycleMember(
        Long playerId,
        int rankNo,
        int position,
        Integer secondaryPosition,
        Integer thirdPosition) {
}
