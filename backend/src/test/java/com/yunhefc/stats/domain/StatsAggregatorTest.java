package com.yunhefc.stats.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.grouping.SavedGroupingSnapshot;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.registration.ConfirmedRoster;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

class StatsAggregatorTest {

    private static final Long TEAM_ID = 1L;
    private static final Long MATCH_ID = 10L;
    private static final LocalDateTime START = ShanghaiTime.parseLenient("2026-03-01T04:00:00Z");

    private static final int INTERNAL = 1;
    private static final int TRAINING = 2;
    private static final int OFFICIAL = 0;
    private static final int IN_PROGRESS = 3;
    private static final int FINISHED = 4;
    private static final int POSTPONED = 5;
    private static final int CANCELLED = 6;

    @Test
    void countsConfirmedRegistrationsForFinishedMatchesOnly() {
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(MATCH_ID, FINISHED), match(11L, IN_PROGRESS),
                        match(12L, CANCELLED)),
                ConfirmedRoster.of(
                        Map.of(MATCH_ID, List.of(1L, 2L), 11L, List.of(3L), 12L, List.of(4L))),
                List.of(), Map.of(), Map.of());

        assertThat(tallies.get(1L).appearances()).isEqualTo(1);
        assertThat(tallies.get(2L).appearances()).isEqualTo(1);
        assertThat(tallies).doesNotContainKey(3L);
        assertThat(tallies).doesNotContainKey(4L);
    }

    @Test
    void countsGoalsAndAssistsButNotOwnGoals() {
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(MATCH_ID, FINISHED)),
                ConfirmedRoster.of(Map.of()),
                List.of(event(MATCH_ID, 0, 1L, 2L), event(MATCH_ID, 1, 1L, null),
                        event(MATCH_ID, 0, 3L, null)),
                Map.of(), Map.of());

        assertThat(tallies.get(1L).goals()).isEqualTo(1);
        assertThat(tallies.get(1L).assists()).isZero();
        assertThat(tallies.get(2L).assists()).isEqualTo(1);
        assertThat(tallies.get(3L).goals()).isEqualTo(1);
    }

    @Test
    void countsOwnGoalsSeparatelyWithoutReducingGoals() {
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(MATCH_ID, FINISHED)),
                ConfirmedRoster.of(Map.of()),
                List.of(event(MATCH_ID, 1, 1L, null)),
                Map.of(), Map.of());

        assertThat(tallies.get(1L).ownGoals()).isEqualTo(1);
        assertThat(tallies.get(1L).goals()).isZero();
    }

    @Test
    void ignoresCancelledMatchesIncludingAppearancesAndWinRate() {
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(MATCH_ID, CANCELLED), match(11L, FINISHED)),
                ConfirmedRoster.of(Map.of(MATCH_ID, List.of(1L), 11L, List.of(1L))),
                List.of(event(MATCH_ID, 0, 1L, 2L), event(MATCH_ID, 1, 1L, null),
                        event(11L, 0, 1L, null)),
                Map.of(MATCH_ID, grouping(MATCH_ID, Map.of(1L, 0))),
                Map.of(MATCH_ID, score(3, 0)));

        assertThat(tallies.get(1L).appearances()).isEqualTo(1);
        assertThat(tallies.get(1L).goals()).isEqualTo(1);
        assertThat(tallies.get(1L).ownGoals()).isZero();
        assertThat(tallies.get(1L).internalAppearances()).isZero();
        assertThat(tallies.get(1L).internalWins()).isZero();
        assertThat(tallies).doesNotContainKey(2L);
    }

    @Test
    void ignoresRecordsForMatchesOutsideWindow() {
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(MATCH_ID, FINISHED)),
                ConfirmedRoster.of(Map.of(99L, List.of(1L))),
                List.of(event(99L, 0, 1L, null)),
                Map.of(), Map.of());

        assertThat(tallies).isEmpty();
    }

    @Test
    void countsInternalAppearancesAndWinsBySavedGroupingSide() {
        Long homeWin = 11L;
        Long awayWin = 12L;
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(homeWin, FINISHED), match(awayWin, FINISHED)),
                ConfirmedRoster.of(
                        Map.of(homeWin, List.of(1L, 2L, 4L), awayWin, List.of(1L, 2L))),
                List.of(),
                Map.of(homeWin, grouping(homeWin, Map.of(1L, 0, 2L, 1, 3L, 0)),
                        awayWin, grouping(awayWin, Map.of(1L, 0, 2L, 1))),
                Map.of(homeWin, score(2, 1), awayWin, score(0, 1)));

        assertThat(tallies.get(1L).internalAppearances()).isEqualTo(2);
        assertThat(tallies.get(1L).internalWins()).isEqualTo(1);
        assertThat(tallies.get(2L).internalAppearances()).isEqualTo(2);
        assertThat(tallies.get(2L).internalWins()).isEqualTo(1);
        // 未确认报名球员即使已分组也不计入胜率分母。
        assertThat(tallies).doesNotContainKey(3L);
        // 确认报名但不在分组内（异常数据）：计入分母，但无归属不计胜场。
        assertThat(tallies.get(4L).internalAppearances()).isEqualTo(1);
        assertThat(tallies.get(4L).internalWins()).isZero();
    }

    @Test
    void drawCountsInDenominatorWithoutWin() {
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(MATCH_ID, FINISHED)),
                ConfirmedRoster.of(Map.of(MATCH_ID, List.of(1L))),
                List.of(),
                Map.of(MATCH_ID, grouping(MATCH_ID, Map.of(1L, 0))),
                Map.of(MATCH_ID, score(1, 1)));

        assertThat(tallies.get(1L).internalAppearances()).isEqualTo(1);
        assertThat(tallies.get(1L).internalWins()).isZero();
    }

    @Test
    void skipsInternalMatchesWithoutGroupingKnownScoreOrFinishedStatus() {
        Long ungrouped = 11L;
        Long unknownScore = 12L;
        Long inProgress = 13L;
        Long training = 14L;
        Long official = 15L;
        Long postponed = 16L;
        Map<Long, PlayerTally> tallies = StatsAggregator.tally(
                List.of(match(ungrouped, FINISHED), match(unknownScore, FINISHED),
                        match(inProgress, IN_PROGRESS), match(training, FINISHED, TRAINING),
                        match(official, FINISHED, OFFICIAL), match(postponed, POSTPONED)),
                ConfirmedRoster.of(Map.of(ungrouped, List.of(1L), unknownScore, List.of(1L),
                        inProgress, List.of(1L), training, List.of(1L),
                        official, List.of(1L), postponed, List.of(1L))),
                List.of(),
                Map.of(unknownScore, grouping(unknownScore, Map.of(1L, 0)),
                        inProgress, grouping(inProgress, Map.of(1L, 0)),
                        training, grouping(training, Map.of(1L, 0)),
                        official, grouping(official, Map.of(1L, 0)),
                        postponed, grouping(postponed, Map.of(1L, 0))),
                Map.of(ungrouped, score(3, 0), inProgress, score(3, 0),
                        training, score(3, 0), official, score(3, 0), postponed, score(3, 0),
                        unknownScore, new InternalMatchScore(null, null)));

        // 出场只按已结束比赛汇总：进行中与已延期不计。
        assertThat(tallies.get(1L).appearances()).isEqualTo(4);
        assertThat(tallies.get(1L).internalAppearances()).isZero();
        assertThat(tallies.get(1L).internalWins()).isZero();
    }

    private static MatchSnapshot match(Long id, int status) {
        return match(id, status, INTERNAL);
    }

    private static MatchSnapshot match(Long id, int status, int type) {
        return new MatchSnapshot(id, TEAM_ID, "统计测试", START, START.plusSeconds(7_200),
                START.minusSeconds(86_400), START.minusSeconds(3_600), 30, 4, 2, "场地",
                status, "橙队", "兰队", null, "2026", type, null, true, null, null);
    }

    private static EventStatsSnapshot event(Long matchId, int type, Long playerId, Long assistId) {
        return new EventStatsSnapshot(matchId, type, playerId, assistId);
    }

    private static SavedGroupingSnapshot grouping(Long matchId, Map<Long, Integer> playerTeams) {
        return new SavedGroupingSnapshot(matchId, START, playerTeams);
    }

    private static InternalMatchScore score(int home, int away) {
        return new InternalMatchScore(home, away);
    }
}
