package com.yunhefc.contracts.registration;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 报名域返回的 CONFIRMED 名单视图：按比赛去重，供出场、球队页与胜率统计共用同一口径。
 */
public record ConfirmedRoster(Map<Long, Set<Long>> playerIdsByMatch) {

    /**
     * 紧凑构造器统一做不可变副本，避免调用方持有可变集合后影响统计口径。
     */
    public ConfirmedRoster {
        Map<Long, Set<Long>> byMatch = new HashMap<>();
        playerIdsByMatch.forEach((matchId, playerIds) ->
                byMatch.put(matchId, Set.copyOf(playerIds)));
        playerIdsByMatch = Map.copyOf(byMatch);
    }

    public static ConfirmedRoster of(Map<Long, List<Long>> confirmedPlayerIdsByMatch) {
        Map<Long, Set<Long>> byMatch = new HashMap<>();
        confirmedPlayerIdsByMatch.forEach((matchId, playerIds) -> {
            Set<Long> ids = new HashSet<>();
            if (playerIds != null) {
                for (Long playerId : playerIds) {
                    if (playerId != null) {
                        ids.add(playerId);
                    }
                }
            }
            byMatch.put(matchId, ids);
        });
        return new ConfirmedRoster(byMatch);
    }

    /**
     * 指定比赛的确认报名球员；无报名返回空集合。
     */
    public Set<Long> playerIds(Long matchId) {
        return playerIdsByMatch.getOrDefault(matchId, Set.of());
    }

    /**
     * 每名球员的确认报名场次数。
     */
    public Map<Long, Integer> confirmedMatchCountsByPlayer() {
        Map<Long, Integer> counts = new HashMap<>();
        playerIdsByMatch.values().forEach(playerIds ->
                playerIds.forEach(playerId -> counts.merge(playerId, 1, Integer::sum)));
        return counts;
    }
}
