package com.yunhefc.fixedgroup.domain;

import com.yunhefc.contracts.player.Position;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 固定组外场位置覆盖：硬目标按第一位置统计（后卫/中场/前锋），第二/第三位置用于比赛补位，
 * 不参与固定组位置缺口（02 §5.18、GROUP-18）。
 */
public final class FixedGroupPositions {

    private static final int DEFENDER = Position.DEFENDER.code();
    private static final int MIDFIELDER = Position.MIDFIELDER.code();
    private static final int FORWARD = Position.FORWARD.code();

    private FixedGroupPositions() {
    }

    public static List<String> missingOutfieldLabels(Set<Integer> positions) {
        List<String> missing = new ArrayList<>();
        if (!positions.contains(DEFENDER)) {
            missing.add("后卫");
        }
        if (!positions.contains(MIDFIELDER)) {
            missing.add("中场");
        }
        if (!positions.contains(FORWARD)) {
            missing.add("前锋");
        }
        return List.copyOf(missing);
    }

    public static int missingOutfieldCount(Set<Integer> positions) {
        return missingOutfieldLabels(positions).size();
    }
}
