package com.yunhefc.query.dto;

import java.util.List;

/**
 * 相互配合（助攻）统计响应（COOP-01）：矩阵、前 10 组合与外挂说明计数。
 */
public final class CooperationDtos {

    private CooperationDtos() {
    }

    public record CooperationView(
            List<CooperationPlayerView> players,
            List<CooperationCellView> cells,
            List<CooperationPairView> topPairs,
            int totalAssists,
            int guestInvolvedAssists) {
    }

    /**
     * 矩阵球员：assists 为行总计（含助攻外挂），assistedGoals 为列总计（含外挂助攻）。
     */
    public record CooperationPlayerView(
            Long playerId,
            String name,
            Integer jersey,
            int assists,
            int assistedGoals) {
    }

    /**
     * 仅正式×正式的非零配合次数；from（助攻）→ to（进球）。
     */
    public record CooperationCellView(Long fromPlayerId, Long toPlayerId, int count) {
    }

    /**
     * 前 10 组合：firstToSecond 为 first 助攻 second，secondToFirst 反之，total 为两者之和。
     */
    public record CooperationPairView(
            Long firstPlayerId,
            Long secondPlayerId,
            int total,
            int firstToSecond,
            int secondToFirst) {
    }
}
