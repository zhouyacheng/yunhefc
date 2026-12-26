package com.yunhefc.grouping.domain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按固定小组分组的自动补位（GROUP-22、P-191）。
 *
 * <p>固定组成员缺席（不在本场 CONFIRMED 名单）时，从机动池按位置与「较少被补入」优先补入：
 * 先看该侧是否缺少第一位置（其次第二/第三位置）对应的外场位置，再看该池内球员已被补入的次数，
 * 最后按季度排名。A 侧先于 B 侧取人，共用同一个机动池与补入计数。
 *
 * <p>纯领域逻辑：不读库、不校验权限；比赛状态、名单指纹与持久化由应用服务负责。
 */
public final class FixedGroupFillPlanner {

    private static final Logger log = LoggerFactory.getLogger(FixedGroupFillPlanner.class);

    public static final String POSITION_MATCH = "POSITION_MATCH";
    public static final String LEAST_FILLED = "LEAST_FILLED";

    private static final int MAX_OUTFIELD = 3;

    private FixedGroupFillPlanner() {
    }

    public record Member(Long playerId, int rankNo, int position,
                         Integer secondaryPosition, Integer thirdPosition) {
    }

    /** side 取 0-A / 1-B。 */
    public record Fill(Long playerId, int side, String reason) {
    }

    public record Selection(List<Long> sideA, List<Long> sideB, List<Fill> fills) {
    }

    /**
     * @param seedA   A 侧已确认的固定组成员
     * @param seedB   B 侧已确认的固定组成员
     * @param targetA A 侧固定组编制人数（含缺席）
     * @param targetB B 侧固定组编制人数（含缺席）
     * @param pool    已确认的机动池成员
     */
    public static Selection plan(List<Member> seedA, List<Member> seedB,
                                 int targetA, int targetB, List<Member> pool) {
        List<Member> sideA = new ArrayList<>(seedA);
        List<Member> sideB = new ArrayList<>(seedB);
        List<Member> remaining = new ArrayList<>(pool);
        Map<Long, Integer> fillCounts = new HashMap<>();
        List<Fill> fills = new ArrayList<>();
        log.info("grouping fixed fill start, seedA={}, seedB={}, targetA={}, targetB={}, pool={}",
                seedA.size(), seedB.size(), targetA, targetB, pool.size());
        fill(sideA, targetA, 0, remaining, fillCounts, fills);
        fill(sideB, targetB, 1, remaining, fillCounts, fills);
        log.info("grouping fixed fill done, sideA={}, sideB={}, fills={}",
                sideA.size(), sideB.size(), fills.size());
        return new Selection(
                sideA.stream().map(Member::playerId).toList(),
                sideB.stream().map(Member::playerId).toList(),
                List.copyOf(fills));
    }

    private static void fill(List<Member> side, int target, int sideCode,
                             List<Member> pool, Map<Long, Integer> fillCounts,
                             List<Fill> fills) {
        while (side.size() < target && !pool.isEmpty()) {
            Member pick = pool.stream()
                    .min(Comparator
                            .comparingInt((Member candidate) -> positionRank(candidate, side))
                            .thenComparingInt(candidate ->
                                    fillCounts.getOrDefault(candidate.playerId(), 0))
                            .thenComparingInt(Member::rankNo)
                            .thenComparing(Member::playerId))
                    .orElse(null);
            if (pick == null) {
                return;
            }
            boolean positionMatch = positionRank(pick, side) < 2;
            pool.remove(pick);
            side.add(pick);
            fillCounts.merge(pick.playerId(), 1, Integer::sum);
            String reason = positionMatch ? POSITION_MATCH : LEAST_FILLED;
            fills.add(new Fill(pick.playerId(), sideCode, reason));
            log.info("grouping fixed fill pick, playerId={}, side={}, reason={}, sideSize={}",
                    pick.playerId(), sideLabel(sideCode), reason, side.size());
        }
    }

    /**
     * 0 = 第一位置补齐该侧缺失的外场位置；1 = 第二/第三位置补齐；2 = 与缺位无关。
     * 门将不进入缺位判断：门将是否齐全由 B06 按两队合计校验（GROUP-18）。
     */
    private static int positionRank(Member candidate, List<Member> side) {
        boolean[] present = new boolean[MAX_OUTFIELD + 1];
        for (Member member : side) {
            if (member.position() >= 1 && member.position() <= MAX_OUTFIELD) {
                present[member.position()] = true;
            }
        }
        if (candidate.position() >= 1 && candidate.position() <= MAX_OUTFIELD
                && !present[candidate.position()]) {
            return 0;
        }
        if (matches(candidate.secondaryPosition(), present)
                || matches(candidate.thirdPosition(), present)) {
            return 1;
        }
        return 2;
    }

    private static boolean matches(Integer position, boolean[] present) {
        return position != null && position >= 1 && position <= MAX_OUTFIELD
                && !present[position];
    }

    private static String sideLabel(int sideCode) {
        return sideCode == 0 ? "A" : "B";
    }
}
