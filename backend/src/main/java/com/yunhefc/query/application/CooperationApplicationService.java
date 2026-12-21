package com.yunhefc.query.application;

import com.yunhefc.contracts.event.EventStatsReadPort;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.contracts.player.PlayerType;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.query.dto.CooperationDtos.CooperationCellView;
import com.yunhefc.query.dto.CooperationDtos.CooperationPairView;
import com.yunhefc.query.dto.CooperationDtos.CooperationPlayerView;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 相互配合（助攻）只读聚合（COOP-01）：汇总全部已结束未取消比赛中 GOAL 的助攻事件。
 * 矩阵与前 5 只计正式×正式；行/列总计分别计入助攻外挂与被外挂助攻，总计含全部合格事件。
 */
@Service
@RequiredArgsConstructor
public class CooperationApplicationService {

    private static final int TOP_PAIR_LIMIT = 5;

    private final TeamReadPort teamReadPort;
    private final MatchReadPort matchReadPort;
    private final EventStatsReadPort eventStatsReadPort;
    private final PlayerReadPort playerReadPort;

    @Transactional(readOnly = true)
    public CooperationView cooperation() {
        Long teamId = teamReadPort.currentTeamId();
        List<Long> matchIds = matchReadPort.findRollupMatches(teamId).stream()
                .filter(MatchSnapshot::finished)
                .map(MatchSnapshot::id)
                .toList();
        List<EventStatsSnapshot> events = matchIds.isEmpty()
                ? List.of()
                : eventStatsReadPort.findByMatchIds(matchIds);
        if (events.isEmpty()) {
            return new CooperationView(List.of(), List.of(), List.of(), 0, 0);
        }
        Set<Long> involvedIds = new LinkedHashSet<>();
        for (EventStatsSnapshot event : events) {
            involvedIds.add(event.playerId());
            involvedIds.add(event.assistPlayerId());
        }
        Map<Long, MatrixPlayer> matrixPlayers = resolveMatrixPlayers(teamId, involvedIds,
                playerReadPort.findByIds(teamId, involvedIds));
        return aggregate(events, matrixPlayers);
    }

    /**
     * 矩阵球员集合：正式球员（含已离队/已注销档案）进入；外挂（type=0）排除；
     * 档案缺失（含已软删除）的球员按规则回退为「球员 #ID」保留在矩阵中。
     */
    /** 矩阵球员的最小展示模型：id、姓名与球衣号（缺失档案时由 fallbackName 兜底）。 */
    record MatrixPlayer(Long id, String name, Integer jersey) {
    }

    static Map<Long, MatrixPlayer> resolveMatrixPlayers(Long teamId, Collection<Long> involvedIds,
                                                        List<PlayerSnapshot> snapshots) {
        Map<Long, PlayerSnapshot> byId = new HashMap<>();
        for (PlayerSnapshot snapshot : snapshots) {
            byId.put(snapshot.id(), snapshot);
        }
        Map<Long, MatrixPlayer> result = new HashMap<>();
        for (Long id : involvedIds) {
            PlayerSnapshot snapshot = byId.get(id);
            if (snapshot == null) {
                result.put(id, new MatrixPlayer(id, fallbackName(id), null));
            } else if (snapshot.type() != null && snapshot.type() == PlayerType.PLAYER.code()) {
                result.put(id, new MatrixPlayer(snapshot.id(), snapshot.name(), snapshot.jersey()));
            }
        }
        return result;
    }

    static CooperationView aggregate(List<EventStatsSnapshot> events,
                                     Map<Long, MatrixPlayer> matrixPlayers) {
        Map<Long, Integer> rowAssists = new HashMap<>();
        Map<Long, Integer> colAssisted = new HashMap<>();
        Map<Long, Map<Long, Integer>> cells = new HashMap<>();
        Set<Long> matrixPlayerIds = new LinkedHashSet<>();
        int totalAssists = 0;
        int guestInvolved = 0;
        for (EventStatsSnapshot event : events) {
            if (!event.personalGoal() || !event.hasAssist()) {
                continue;
            }
            totalAssists++;
            Long scorer = event.playerId();
            Long assister = event.assistPlayerId();
            boolean formalScorer = matrixPlayers.containsKey(scorer);
            boolean formalAssister = matrixPlayers.containsKey(assister);
            if (formalAssister) {
                rowAssists.merge(assister, 1, Integer::sum);
                matrixPlayerIds.add(assister);
            }
            if (formalScorer) {
                colAssisted.merge(scorer, 1, Integer::sum);
                matrixPlayerIds.add(scorer);
            }
            if (formalAssister && formalScorer) {
                cells.computeIfAbsent(assister, ignored -> new HashMap<>())
                        .merge(scorer, 1, Integer::sum);
            }
            if (!formalAssister || !formalScorer) {
                guestInvolved++;
            }
        }
        List<MatrixPlayer> ordered = matrixPlayerIds.stream()
                .map(matrixPlayers::get)
                .sorted(playerOrder(rowAssists, colAssisted))
                .toList();
        List<CooperationPlayerView> players = new ArrayList<>(ordered.size());
        for (MatrixPlayer player : ordered) {
            players.add(new CooperationPlayerView(
                    player.id(),
                    displayName(player),
                    player.jersey(),
                    rowAssists.getOrDefault(player.id(), 0),
                    colAssisted.getOrDefault(player.id(), 0)));
        }
        List<CooperationCellView> cellViews = new ArrayList<>();
        List<PairRow> pairs = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            Long fromId = ordered.get(i).id();
            for (int j = 0; j < ordered.size(); j++) {
                int count = cellCount(cells, fromId, ordered.get(j).id());
                if (count > 0) {
                    cellViews.add(new CooperationCellView(fromId, ordered.get(j).id(), count));
                }
            }
        }
        for (int i = 0; i < ordered.size(); i++) {
            for (int j = i + 1; j < ordered.size(); j++) {
                int firstToSecond = cellCount(cells, ordered.get(i).id(), ordered.get(j).id());
                int secondToFirst = cellCount(cells, ordered.get(j).id(), ordered.get(i).id());
                if (firstToSecond + secondToFirst > 0) {
                    pairs.add(new PairRow(ordered.get(i), ordered.get(j),
                            firstToSecond, secondToFirst));
                }
            }
        }
        pairs.sort(pairOrder());
        List<CooperationPairView> topPairs = new ArrayList<>(Math.min(TOP_PAIR_LIMIT, pairs.size()));
        for (PairRow pair : pairs) {
            if (topPairs.size() >= TOP_PAIR_LIMIT) {
                break;
            }
            topPairs.add(new CooperationPairView(
                    pair.first().id(), pair.second().id(),
                    pair.total(), pair.firstToSecond(), pair.secondToFirst()));
        }
        return new CooperationView(players, cellViews, topPairs, totalAssists, guestInvolved);
    }

    private record PairRow(MatrixPlayer first, MatrixPlayer second,
                           int firstToSecond, int secondToFirst) {

        int total() {
            return firstToSecond + secondToFirst;
        }

        int minJersey() {
            int firstJersey = first.jersey() == null ? Integer.MAX_VALUE : first.jersey();
            int secondJersey = second.jersey() == null ? Integer.MAX_VALUE : second.jersey();
            return Math.min(firstJersey, secondJersey);
        }

        long minPlayerId() {
            return Math.min(first.id(), second.id());
        }

        long maxPlayerId() {
            return Math.max(first.id(), second.id());
        }
    }

    private static Comparator<PairRow> pairOrder() {
        return Comparator.<PairRow>comparingInt(PairRow::total).reversed()
                .thenComparingInt(PairRow::minJersey)
                .thenComparingLong(PairRow::minPlayerId)
                .thenComparingLong(PairRow::maxPlayerId);
    }

    private static Comparator<MatrixPlayer> playerOrder(Map<Long, Integer> rowAssists,
                                                       Map<Long, Integer> colAssisted) {
        return Comparator
                .comparingInt((MatrixPlayer player) -> rowAssists.getOrDefault(player.id(), 0)).reversed()
                .thenComparing(Comparator
                        .comparingInt((MatrixPlayer player) ->
                                colAssisted.getOrDefault(player.id(), 0)).reversed())
                .thenComparing((a, b) -> compareNullableInt(a.jersey(), b.jersey()))
                .thenComparingLong(MatrixPlayer::id);
    }

    private static int compareNullableInt(Integer a, Integer b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }
        return Integer.compare(a, b);
    }

    private static int cellCount(Map<Long, Map<Long, Integer>> cells, Long from, Long to) {
        return cells.getOrDefault(from, Map.of()).getOrDefault(to, 0);
    }

    private static String displayName(MatrixPlayer player) {
        String name = player.name();
        return name == null || name.isBlank() ? fallbackName(player.id()) : name;
    }

    private static String fallbackName(Long playerId) {
        return "球员 #" + playerId;
    }
}
