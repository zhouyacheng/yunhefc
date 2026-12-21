package com.yunhefc.query.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.player.PlayerSnapshot;
import com.yunhefc.query.application.CooperationDataService.MatrixPlayer;
import com.yunhefc.query.dto.CooperationDtos.CooperationCellView;
import com.yunhefc.query.dto.CooperationDtos.CooperationPairView;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class CooperationDataServiceTest {

    private static final int GOAL = 0;
    private static final int OWN_GOAL = 1;
    private static final int SUBSTITUTION = 2;

    @Test
    void emptyEventsProduceEmptyView() {
        CooperationView view = CooperationDataService.aggregate(List.of(), Map.of());

        assertThat(view.players()).isEmpty();
        assertThat(view.cells()).isEmpty();
        assertThat(view.topPairs()).isEmpty();
        assertThat(view.totalAssists()).isZero();
        assertThat(view.guestInvolvedAssists()).isZero();
    }

    @Test
    void onlyGoalWithAssistCountsAndFormalPairsFillMatrix() {
        Map<Long, MatrixPlayer> formal = Map.of(
                1L, matrix(1L, "甲", 10),
                2L, matrix(2L, "乙", 7),
                3L, matrix(3L, "丙", null));
        List<EventStatsSnapshot> events = List.of(
                goal(1L, 2L),
                goal(1L, 2L),
                goal(2L, 1L),
                goal(1L, 3L),
                new EventStatsSnapshot(100L, OWN_GOAL, 1L, 2L),
                new EventStatsSnapshot(101L, SUBSTITUTION, 1L, 2L),
                new EventStatsSnapshot(102L, GOAL, 1L, null));

        CooperationView view = CooperationDataService.aggregate(events, formal);

        assertThat(view.totalAssists()).isEqualTo(4);
        assertThat(view.guestInvolvedAssists()).isZero();
        assertThat(view.players())
                .extracting(p -> p.playerId(), p -> p.assists(), p -> p.assistedGoals())
                .containsExactly(
                        tuple(2L, 2, 1),
                        tuple(1L, 1, 3),
                        tuple(3L, 1, 0));
        assertThat(view.cells()).containsExactly(
                new CooperationCellView(2L, 1L, 2),
                new CooperationCellView(1L, 2L, 1),
                new CooperationCellView(3L, 1L, 1));
        assertThat(view.topPairs()).containsExactly(
                new CooperationPairView(2L, 1L, 3, 2, 1),
                new CooperationPairView(1L, 3L, 1, 0, 1));
    }

    @Test
    void guestEventsCountInPlayerTotalsButNotInMatrixOrTopPairs() {
        Map<Long, MatrixPlayer> formal = Map.of(
                1L, matrix(1L, "甲", 10),
                2L, matrix(2L, "乙", 7));
        long guest = 99L;
        List<EventStatsSnapshot> events = List.of(
                goal(1L, 2L),
                // 正式助攻外挂：计入助攻者行总计与总计，不入矩阵与前 10。
                goal(guest, 1L),
                // 外挂助攻正式：计入进球者列总计与总计，不入矩阵与前 10。
                goal(1L, guest),
                // 外挂进球外挂助攻：仅计入总计与外挂事件计数。
                goal(guest, guest));

        CooperationView view = CooperationDataService.aggregate(events, formal);

        assertThat(view.totalAssists()).isEqualTo(4);
        assertThat(view.guestInvolvedAssists()).isEqualTo(3);
        assertThat(view.players())
                .extracting(p -> p.playerId(), p -> p.assists(), p -> p.assistedGoals())
                .containsExactly(
                        tuple(1L, 1, 2),
                        tuple(2L, 1, 0));
        assertThat(view.cells()).containsExactly(new CooperationCellView(2L, 1L, 1));
        assertThat(view.topPairs()).containsExactly(new CooperationPairView(1L, 2L, 1, 0, 1));
    }

    @Test
    void playersWithOnlyGuestEventsStillAppearWithZeroMatrixTotalsPerDirection() {
        Map<Long, MatrixPlayer> formal = Map.of(1L, matrix(1L, "甲", 10));
        long guest = 99L;
        List<EventStatsSnapshot> events = List.of(
                goal(guest, 1L),
                goal(1L, guest));

        CooperationView view = CooperationDataService.aggregate(events, formal);

        assertThat(view.players()).hasSize(1);
        assertThat(view.players().getFirst().assists()).isEqualTo(1);
        assertThat(view.players().getFirst().assistedGoals()).isEqualTo(1);
        assertThat(view.cells()).isEmpty();
        assertThat(view.topPairs()).isEmpty();
        assertThat(view.totalAssists()).isEqualTo(2);
        assertThat(view.guestInvolvedAssists()).isEqualTo(2);
    }

    @Test
    void resolveMatrixPlayersKeepsFormalExcludesGuestAndFallsBackMissingProfile() {
        List<PlayerSnapshot> snapshots = List.of(
                formal(1L, "甲", 10),
                new PlayerSnapshot(2L, 1L, 2L, "外挂", 30, 0, 2,
                        BigDecimal.ONE, null, null, null, null));

        Map<Long, MatrixPlayer> resolved = CooperationDataService.resolveMatrixPlayers(
                List.of(1L, 2L, 99L), snapshots);

        assertThat(resolved.keySet()).containsExactlyInAnyOrder(1L, 99L);
        assertThat(resolved.get(1L).name()).isEqualTo("甲");
        assertThat(resolved.get(1L).jersey()).isEqualTo(10);
        assertThat(resolved.get(99L).name()).isEqualTo("球员 #99");
        assertThat(resolved.get(99L).jersey()).isNull();
    }

    @Test
    void missingProfilePlayerParticipatesInMatrixAsFallbackLabel() {
        Map<Long, MatrixPlayer> matrixPlayers = CooperationDataService.resolveMatrixPlayers(
                List.of(1L, 99L), List.of(formal(1L, "甲", 10)));
        List<EventStatsSnapshot> events = List.of(goal(99L, 1L), goal(1L, 99L));

        CooperationView view = CooperationDataService.aggregate(events, matrixPlayers);

        assertThat(view.players())
                .extracting(p -> p.playerId(), p -> p.name(), p -> p.jersey())
                .containsExactly(
                        tuple(1L, "甲", 10),
                        tuple(99L, "球员 #99", null));
        assertThat(view.cells()).hasSize(2);
        assertThat(view.topPairs()).singleElement()
                .extracting(p -> p.total(), p -> p.firstToSecond(), p -> p.secondToFirst())
                .containsExactly(2, 1, 1);
    }

    @Test
    void idsAbsentFromMatrixPlayerMapAreTreatedAsGuests() {
        Map<Long, MatrixPlayer> formal = new HashMap<>();
        formal.put(1L, matrix(1L, "甲", 10));
        List<EventStatsSnapshot> events = List.of(goal(2L, 1L), goal(3L, 1L));

        CooperationView view = CooperationDataService.aggregate(events, formal);

        assertThat(view.players()).extracting(p -> p.playerId()).containsExactly(1L);
        assertThat(view.players().getFirst().assists()).isEqualTo(2);
        assertThat(view.cells()).isEmpty();
        assertThat(view.guestInvolvedAssists()).isEqualTo(2);
    }

    @Test
    void topPairsTieBreakBySmallerJerseyThenPlayerIdAndCapAtTen() {
        Map<Long, MatrixPlayer> formal = new HashMap<>();
        // 每对总数均为 1；球衣号：1 无号码，2 号 20，3 号 5，4 号 5，5 号 3，6 号 4，
        // 7 号 6，8 号 7，9 号 8，10 号 9，11 号 10，12 号 11（共 11 对，截断为前 10）。
        formal.put(1L, matrix(1L, "无号", null));
        formal.put(2L, matrix(2L, "二十", 20));
        formal.put(3L, matrix(3L, "五甲", 5));
        formal.put(4L, matrix(4L, "五乙", 5));
        formal.put(5L, matrix(5L, "三号", 3));
        formal.put(6L, matrix(6L, "四号", 4));
        formal.put(7L, matrix(7L, "六号", 6));
        formal.put(8L, matrix(8L, "七号", 7));
        formal.put(9L, matrix(9L, "八号", 8));
        formal.put(10L, matrix(10L, "九号", 9));
        formal.put(11L, matrix(11L, "十号", 10));
        formal.put(12L, matrix(12L, "十一号", 11));
        List<EventStatsSnapshot> events = List.of(
                goal(2L, 1L),
                goal(3L, 1L),
                goal(4L, 1L),
                goal(5L, 1L),
                goal(6L, 1L),
                goal(7L, 1L),
                goal(8L, 1L),
                goal(9L, 1L),
                goal(10L, 1L),
                goal(11L, 1L),
                goal(12L, 1L));

        CooperationView view = CooperationDataService.aggregate(events, formal);

        assertThat(view.topPairs()).hasSize(10);
        assertThat(view.topPairs())
                .extracting(p -> p.firstPlayerId(), p -> p.secondPlayerId())
                .containsExactly(
                        tuple(1L, 5L),
                        tuple(1L, 6L),
                        tuple(1L, 3L),
                        tuple(1L, 4L),
                        tuple(1L, 7L),
                        tuple(1L, 8L),
                        tuple(1L, 9L),
                        tuple(1L, 10L),
                        tuple(1L, 11L),
                        tuple(1L, 12L));
    }

    @Test
    void matrixOrderUsesAssistsThenAssistedGoalsThenJerseyThenId() {
        Map<Long, MatrixPlayer> formal = new HashMap<>();
        formal.put(1L, matrix(1L, "少助攻", 1));
        formal.put(2L, matrix(2L, "同助攻号码大", 9));
        formal.put(3L, matrix(3L, "同助攻号码小", 3));
        formal.put(4L, matrix(4L, "同助攻无号", null));
        List<EventStatsSnapshot> events = List.of(
                goal(1L, 3L), goal(1L, 3L), goal(1L, 3L), goal(1L, 3L),
                goal(2L, 3L), goal(2L, 3L), goal(2L, 4L), goal(2L, 4L),
                goal(3L, 4L), goal(3L, 4L), goal(3L, 4L), goal(3L, 2L),
                goal(4L, 2L), goal(4L, 1L), goal(4L, 1L), goal(4L, 1L));

        CooperationView view = CooperationDataService.aggregate(events, formal);

        assertThat(view.players())
                .extracting(p -> p.playerId(), p -> p.assists(), p -> p.assistedGoals())
                .containsExactly(
                        tuple(3L, 6, 4),
                        tuple(4L, 5, 4),
                        tuple(1L, 3, 4),
                        tuple(2L, 2, 4));
    }

    @Test
    void blankNameFallsBackToPlayerIdLabel() {
        Map<Long, MatrixPlayer> formal = Map.of(
                1L, matrix(1L, " ", 10),
                2L, matrix(2L, "乙", 7));

        CooperationView view = CooperationDataService.aggregate(
                List.of(goal(2L, 1L)), formal);

        assertThat(view.players())
                .filteredOn(p -> p.playerId() == 1L)
                .extracting(p -> p.name())
                .containsExactly("球员 #1");
    }

    private static EventStatsSnapshot goal(Long scorerId, Long assisterId) {
        return new EventStatsSnapshot(100L, GOAL, scorerId, assisterId);
    }

    private static PlayerSnapshot formal(Long id, String name, Integer jersey) {
        return new PlayerSnapshot(id, 1L, id, name, jersey, 1, 2,
                new BigDecimal("3.00"), null, null, null, null);
    }

    private static MatrixPlayer matrix(Long id, String name, Integer jersey) {
        return new MatrixPlayer(id, name, jersey);
    }
}
