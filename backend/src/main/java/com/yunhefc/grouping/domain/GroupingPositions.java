package com.yunhefc.grouping.domain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 分组用的「有效位置」：每名球员只对应一个位置。
 *
 * <p>默认策略直接使用第一位置；位置均衡策略按门将→后卫→中场→前锋顺序，
 * 当某位置有效覆盖不足 2 人时，从第二/第三位置包含该位置、且当前所在位置
 * 人数 ≥3 的球员中补位。第二位置优先于第三位置，同级按 playerId 升序；
 * 每名球员最多改派一次，不级联、不回溯，保证结果与输入顺序无关。
 */
public final class GroupingPositions {

    private static final Logger log = LoggerFactory.getLogger(GroupingPositions.class);

    private static final int MIN_COVERAGE = 2;
    private static final int MIN_DONOR_COUNT = 3;
    private static final int MAX_POSITION = 3;

    private GroupingPositions() {
    }

    public static Map<Long, Integer> effective(List<GroupingCandidate> candidates,
                                               GroupingStrategy strategy) {
        Map<Long, Integer> positions = new HashMap<>();
        candidates.forEach(candidate ->
                positions.put(candidate.playerId(), candidate.position()));
        if (strategy != GroupingStrategy.POSITION_BALANCED) {
            return positions;
        }

        List<GroupingCandidate> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.comparing(GroupingCandidate::playerId));
        int[] counts = new int[MAX_POSITION + 1];
        for (GroupingCandidate candidate : ordered) {
            if (candidate.position() >= 0 && candidate.position() <= MAX_POSITION) {
                counts[candidate.position()]++;
            }
        }

        Set<Long> reassigned = new HashSet<>();
        for (int target = 0; target <= MAX_POSITION; target++) {
            while (counts[target] < MIN_COVERAGE) {
                GroupingCandidate pick = null;
                int pickRank = Integer.MAX_VALUE;
                for (GroupingCandidate candidate : ordered) {
                    if (reassigned.contains(candidate.playerId())) {
                        continue;
                    }
                    int current = positions.get(candidate.playerId());
                    if (current == target || current < 0 || current > MAX_POSITION) {
                        continue;
                    }
                    if (counts[current] < MIN_DONOR_COUNT) {
                        continue;
                    }
                    int rank = rankOf(candidate, target);
                    if (rank < 0) {
                        continue;
                    }
                    if (pick == null || rank < pickRank
                            || (rank == pickRank
                            && candidate.playerId() < pick.playerId())) {
                        pick = candidate;
                        pickRank = rank;
                    }
                }
                if (pick == null) {
                    break;
                }
                int from = positions.get(pick.playerId());
                counts[from]--;
                counts[target]++;
                positions.put(pick.playerId(), target);
                reassigned.add(pick.playerId());
                log.info("grouping position reassigned, playerId={}, fromPosition={}, "
                                + "toPosition={}, basisRank={}",
                        pick.playerId(), from, target, rankOf(pick, target));
            }
        }
        return positions;
    }

    private static int rankOf(GroupingCandidate candidate, int target) {
        if (candidate.secondaryPosition() != null && candidate.secondaryPosition() == target) {
            return 0;
        }
        if (candidate.thirdPosition() != null && candidate.thirdPosition() == target) {
            return 1;
        }
        return -1;
    }
}
