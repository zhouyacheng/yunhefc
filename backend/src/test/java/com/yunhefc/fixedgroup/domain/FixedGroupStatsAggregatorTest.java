package com.yunhefc.fixedgroup.domain;

import com.yunhefc.contracts.attendance.AttendanceSnapshot;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.grouping.SavedGroupingSnapshot;
import com.yunhefc.contracts.match.MatchSnapshot;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

class FixedGroupStatsAggregatorTest {

    private static final Long TEAM_ID = 1L;
    private static final FixedGroupWindow WINDOW = FixedGroupWindow.ofQuarter("2027Q1");

    private static final int OFFICIAL = 0;
    private static final int INTERNAL = 1;
    private static final int IN_PROGRESS = 3;
    private static final int FINISHED = 4;
    private static final int CANCELLED = 6;

    private static final int PRESENT = 0;
    private static final int ABSENT = 1;
    private static final int TEMP_PRESENT = 2;

    private static final int GOAL = 0;
    private static final int OWN_GOAL = 1;

    @Test
    void countsAttendanceInsideWindowAndRegisteredPeriod() {
        List<MatchSnapshot> matches = List.of(
                match(1, INTERNAL, FINISHED, LocalDate.of(2026, 10, 5)),
                match(2, INTERNAL, FINISHED, LocalDate.of(2026, 12, 15)),
                match(3, OFFICIAL, FINISHED, LocalDate.of(2026, 11, 10)),
                match(4, INTERNAL, FINISHED, LocalDate.of(2026, 11, 20)),
                match(5, INTERNAL, CANCELLED, LocalDate.of(2026, 11, 25)),
                match(6, INTERNAL, IN_PROGRESS, LocalDate.of(2026, 12, 1)),
                match(7, INTERNAL, FINISHED, LocalDate.of(2026, 9, 30)),
                match(8, INTERNAL, FINISHED, LocalDate.of(2026, 12, 16)));
        List<FixedGroupRosterPlayer> roster = List.of(
                player(1, "4.00", 1, LocalDate.of(2026, 1, 1)),
                player(2, "3.50", 2, LocalDate.of(2026, 11, 1)),
                player(3, "3.00", 3, LocalDate.of(2026, 12, 15)),
                player(4, "2.50", 1, LocalDate.of(2026, 12, 16)));
        List<AttendanceSnapshot> attendance = List.of(
                attendance(1, 1, PRESENT),
                attendance(2, 1, TEMP_PRESENT),
                attendance(2, 2, PRESENT),
                attendance(2, 3, ABSENT),
                attendance(3, 1, ABSENT),
                attendance(3, 2, TEMP_PRESENT),
                attendance(4, 1, PRESENT),
                attendance(4, 2, PRESENT),
                attendance(4, 4, PRESENT),
                attendance(7, 1, PRESENT),
                attendance(8, 4, PRESENT),
                attendance(5, 1, PRESENT),
                attendance(6, 1, PRESENT));

        List<FixedGroupPlayerStat> stats = FixedGroupStatsAggregator.aggregate(
                WINDOW, roster, matches, attendance, List.of(), Map.of(), Map.of());

        FixedGroupPlayerStat first = stat(stats, 1);
        assertThat(first.attendanceTotal()).isEqualTo(4);
        assertThat(first.attendancePresent()).isEqualTo(3);
        assertThat(first.attendanceRate()).isEqualByComparingTo("0.7500");
        assertThat(first.star()).isEqualByComparingTo("4.00");
        assertThat(first.position()).isEqualTo(1);
        assertThat(first.winRate()).isNull();

        FixedGroupPlayerStat second = stat(stats, 2);
        assertThat(second.attendanceTotal()).isEqualTo(3);
        assertThat(second.attendancePresent()).isEqualTo(3);
        assertThat(second.attendanceRate()).isEqualByComparingTo("1.0000");

        FixedGroupPlayerStat third = stat(stats, 3);
        assertThat(third.attendanceTotal()).isEqualTo(1);
        assertThat(third.attendancePresent()).isZero();
        assertThat(third.attendanceRate()).isEqualByComparingTo("0.0000");

        FixedGroupPlayerStat fourth = stat(stats, 4);
        assertThat(fourth.attendanceTotal()).isZero();
        assertThat(fourth.attendancePresent()).isZero();
        assertThat(fourth.attendanceRate()).isEqualByComparingTo("0.0000");
    }

    @Test
    void computesWinRateFromSavedInternalGroupingsWithDrawAsNoWin() {
        List<MatchSnapshot> matches = List.of(
                match(1, INTERNAL, FINISHED, LocalDate.of(2026, 10, 5)),
                match(2, INTERNAL, FINISHED, LocalDate.of(2026, 12, 15)),
                match(3, INTERNAL, FINISHED, LocalDate.of(2026, 11, 20)));
        List<FixedGroupRosterPlayer> roster = List.of(
                player(1, "4.00", 1, LocalDate.of(2026, 1, 1)),
                player(2, "3.50", 2, LocalDate.of(2026, 1, 1)),
                player(3, "3.00", 3, LocalDate.of(2026, 1, 1)),
                player(5, "2.00", 1, LocalDate.of(2026, 1, 1)));
        List<AttendanceSnapshot> attendance = List.of(
                attendance(1, 1, PRESENT),
                attendance(1, 2, PRESENT),
                attendance(1, 5, TEMP_PRESENT),
                attendance(2, 1, PRESENT),
                attendance(2, 2, PRESENT),
                attendance(3, 1, PRESENT),
                attendance(3, 2, PRESENT));
        Map<Long, SavedGroupingSnapshot> groupings = Map.of(
                1L, grouping(1, Map.of(1L, 0, 2L, 1)),
                2L, grouping(2, Map.of(1L, 0, 2L, 1)));
        Map<Long, FixedGroupMatchScore> scores = Map.of(
                1L, new FixedGroupMatchScore(2, 1),
                2L, new FixedGroupMatchScore(1, 1));

        List<FixedGroupPlayerStat> stats = FixedGroupStatsAggregator.aggregate(
                WINDOW, roster, matches, attendance, List.of(), groupings, scores);

        assertThat(stat(stats, 1).winRate()).isEqualByComparingTo("0.5000");
        assertThat(stat(stats, 2).winRate()).isEqualByComparingTo("0.0000");
        assertThat(stat(stats, 3).winRate()).isNull();
        // 临时到场且不在分组内仍计入胜率分母，但没有胜场归属。
        assertThat(stat(stats, 5).winRate()).isEqualByComparingTo("0.0000");
        assertThat(stat(stats, 5).attendancePresent()).isEqualTo(1);
    }

    @Test
    void countsGoalsAndAssistsButNotOwnGoals() {
        List<MatchSnapshot> matches = List.of(
                match(1, INTERNAL, FINISHED, LocalDate.of(2026, 10, 5)),
                match(2, OFFICIAL, FINISHED, LocalDate.of(2026, 11, 10)),
                match(3, INTERNAL, FINISHED, LocalDate.of(2026, 9, 30)),
                match(4, INTERNAL, CANCELLED, LocalDate.of(2026, 11, 25)));
        List<FixedGroupRosterPlayer> roster = List.of(
                player(1, "4.00", 1, LocalDate.of(2026, 1, 1)),
                player(2, "3.50", 2, LocalDate.of(2026, 1, 1)));
        List<EventStatsSnapshot> events = List.of(
                event(1, GOAL, 1, 2L),
                event(1, OWN_GOAL, 1, null),
                event(1, GOAL, 2, 1L),
                event(2, GOAL, 1, null),
                event(3, GOAL, 1, null),
                event(4, GOAL, 1, null));

        List<FixedGroupPlayerStat> stats = FixedGroupStatsAggregator.aggregate(
                WINDOW, roster, matches, List.of(), events, Map.of(), Map.of());

        assertThat(stat(stats, 1).goals()).isEqualTo(2);
        assertThat(stat(stats, 1).assists()).isEqualTo(1);
        assertThat(stat(stats, 2).goals()).isEqualTo(1);
        assertThat(stat(stats, 2).assists()).isEqualTo(1);
    }

    @Test
    void zeroMatchesYieldZeroRateAndNullWinRate() {
        List<FixedGroupPlayerStat> stats = FixedGroupStatsAggregator.aggregate(
                WINDOW,
                List.of(player(1, "3.00", 2, LocalDate.of(2026, 1, 1))),
                List.of(), List.of(), List.of(), Map.of(), Map.of());

        assertThat(stat(stats, 1).attendanceTotal()).isZero();
        assertThat(stat(stats, 1).attendanceRate()).isEqualByComparingTo("0.0000");
        assertThat(stat(stats, 1).winRate()).isNull();
        assertThat(stat(stats, 1).star()).isEqualByComparingTo("3.00");
    }

    @Test
    void defaultsMissingSkillToThreeStars() {
        List<FixedGroupPlayerStat> stats = FixedGroupStatsAggregator.aggregate(
                WINDOW,
                List.of(new FixedGroupRosterPlayer(1L, null, 2, null, null, null)),
                List.of(), List.of(), List.of(), Map.of(), Map.of());

        assertThat(stat(stats, 1).star()).isEqualByComparingTo("3.00");
    }

    private static FixedGroupPlayerStat stat(List<FixedGroupPlayerStat> stats, long playerId) {
        return stats.stream()
                .filter(stat -> Objects.equals(stat.playerId(), playerId))
                .findFirst()
                .orElseThrow();
    }

    private static MatchSnapshot match(long id, int type, int status, LocalDate date) {
        LocalDateTime start = date.atTime(10, 0);
        return new MatchSnapshot(id, TEAM_ID, "m" + id, start, start.plusHours(2),
                start.minusDays(1), start.minusHours(1), 20, 0, 0, "venue", status,
                "A", "B", start, "2026", type, 0, false, (int) id, (int) id);
    }

    private static AttendanceSnapshot attendance(long matchId, long playerId, int status) {
        return new AttendanceSnapshot(matchId * 1000 + playerId, matchId, playerId,
                status, null, 0, null, null);
    }

    private static EventStatsSnapshot event(long matchId, int type, long playerId, Long assistPlayerId) {
        return new EventStatsSnapshot(matchId, type, playerId, assistPlayerId);
    }

    private static FixedGroupRosterPlayer player(long id, String skill, int position, LocalDate joined) {
        return new FixedGroupRosterPlayer(id, new BigDecimal(skill), position, null, null,
                joined.atStartOfDay());
    }

    private static SavedGroupingSnapshot grouping(long matchId, Map<Long, Integer> playerTeams) {
        return new SavedGroupingSnapshot(matchId, LocalDateTime.of(2026, 10, 5, 20, 0), playerTeams);
    }
}
