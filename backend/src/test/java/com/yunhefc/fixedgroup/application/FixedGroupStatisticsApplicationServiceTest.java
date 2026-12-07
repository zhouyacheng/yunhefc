package com.yunhefc.fixedgroup.application;

import com.yunhefc.contracts.attendance.AttendanceReadPort;
import com.yunhefc.contracts.attendance.AttendanceSnapshot;
import com.yunhefc.contracts.event.EventStatsReadPort;
import com.yunhefc.contracts.event.EventStatsSnapshot;
import com.yunhefc.contracts.grouping.GroupingReadPort;
import com.yunhefc.contracts.grouping.SavedGroupingSnapshot;
import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.match.MatchSummaryReadPort;
import com.yunhefc.contracts.match.MatchSummarySnapshot;
import com.yunhefc.contracts.player.PlayerReadPort;
import com.yunhefc.contracts.player.PlayerRosterSnapshot;
import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class FixedGroupStatisticsApplicationServiceTest {

    private static final Long TEAM_ID = 1L;
    private static final FixedGroupWindow WINDOW = FixedGroupWindow.ofQuarter("2027Q1");

    private static final int OFFICIAL = 0;
    private static final int INTERNAL = 1;
    private static final int IN_PROGRESS = 3;
    private static final int FINISHED = 4;
    private static final int CANCELLED = 6;

    private final TeamReadPort teamReadPort = mock(TeamReadPort.class);
    private final PlayerReadPort playerReadPort = mock(PlayerReadPort.class);
    private final MatchReadPort matchReadPort = mock(MatchReadPort.class);
    private final AttendanceReadPort attendanceReadPort = mock(AttendanceReadPort.class);
    private final EventStatsReadPort eventStatsReadPort = mock(EventStatsReadPort.class);
    private final GroupingReadPort groupingReadPort = mock(GroupingReadPort.class);
    private final MatchSummaryReadPort matchSummaryReadPort = mock(MatchSummaryReadPort.class);

    private final FixedGroupStatisticsApplicationService service =
            new FixedGroupStatisticsApplicationService(teamReadPort, playerReadPort, matchReadPort,
                    attendanceReadPort, eventStatsReadPort, groupingReadPort, matchSummaryReadPort);

    @Test
    void readsEachPortOnceWithEligibleMatchIdsAndComputesRanking() {
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(playerReadPort.findActiveRoster(TEAM_ID)).thenReturn(List.of(
                rosterPlayer(1L, "4.00", 1),
                rosterPlayer(2L, "3.00", 2)));
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of(
                match(1L, INTERNAL, FINISHED, LocalDate.of(2026, 10, 5)),
                match(2L, INTERNAL, FINISHED, LocalDate.of(2026, 9, 30)),
                match(3L, INTERNAL, CANCELLED, LocalDate.of(2026, 11, 1)),
                match(4L, INTERNAL, IN_PROGRESS, LocalDate.of(2026, 11, 2)),
                match(5L, OFFICIAL, FINISHED, LocalDate.of(2026, 11, 3))));
        when(attendanceReadPort.findByMatchIds(any())).thenReturn(List.of(
                attendance(1L, 1L, 0),
                attendance(1L, 2L, 0),
                attendance(5L, 1L, 0)));
        when(eventStatsReadPort.findByMatchIds(any())).thenReturn(List.of(
                new EventStatsSnapshot(1L, 0, 1L, 2L)));
        when(groupingReadPort.findSavedByMatchIds(any())).thenReturn(Map.of(
                1L, new SavedGroupingSnapshot(1L,
                        LocalDateTime.of(2026, 10, 5, 20, 0), Map.of(1L, 0, 2L, 1))));
        when(matchSummaryReadPort.findSummaries(any(), eq(TEAM_ID))).thenReturn(Map.of(
                1L, summary(1L, 2, 0)));

        FixedGroupStatisticsResult result = service.compute(WINDOW, 42L);

        assertThat(result.window()).isEqualTo(WINDOW);
        assertThat(result.seed()).isEqualTo(42L);
        assertThat(result.ranking()).extracting(player -> player.player().playerId())
                .containsExactly(1L, 2L);
        assertThat(result.ranking().get(0).player().attendanceRate())
                .isEqualByComparingTo("1.0000");
        assertThat(result.ranking().get(0).player().winRate())
                .isEqualByComparingTo("1.0000");
        assertThat(result.ranking().get(0).player().goals()).isEqualTo(1);
        assertThat(result.ranking().get(1).player().winRate())
                .isEqualByComparingTo("0.0000");
        assertThat(result.ranking().get(1).player().assists()).isEqualTo(1);

        verify(playerReadPort, times(1)).findActiveRoster(TEAM_ID);
        verify(matchReadPort, times(1)).findRollupMatches(TEAM_ID);

        ArgumentCaptor<Collection<Long>> attendanceIds = captureIds();
        verify(attendanceReadPort, times(1)).findByMatchIds(attendanceIds.capture());
        assertThat(attendanceIds.getValue()).containsExactlyInAnyOrder(1L, 5L);

        ArgumentCaptor<Collection<Long>> eventIds = captureIds();
        verify(eventStatsReadPort, times(1)).findByMatchIds(eventIds.capture());
        assertThat(eventIds.getValue()).containsExactlyInAnyOrder(1L, 5L);

        ArgumentCaptor<Collection<Long>> internalIds = captureIds();
        verify(groupingReadPort, times(1)).findSavedByMatchIds(internalIds.capture());
        assertThat(internalIds.getValue()).containsExactly(1L);

        ArgumentCaptor<Collection<Long>> scoreIds = captureIds();
        verify(matchSummaryReadPort, times(1)).findSummaries(scoreIds.capture(), eq(TEAM_ID));
        assertThat(scoreIds.getValue()).containsExactly(1L);
    }

    @Test
    void skipsBatchReadsWhenNoMatchFallsInWindow() {
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(playerReadPort.findActiveRoster(TEAM_ID)).thenReturn(List.of(
                rosterPlayer(1L, "4.00", 1)));
        when(matchReadPort.findRollupMatches(TEAM_ID)).thenReturn(List.of(
                match(2L, INTERNAL, FINISHED, LocalDate.of(2026, 9, 30)),
                match(3L, INTERNAL, CANCELLED, LocalDate.of(2026, 11, 1)),
                match(4L, INTERNAL, IN_PROGRESS, LocalDate.of(2026, 11, 2))));

        FixedGroupStatisticsResult result = service.compute(WINDOW, 5L);

        assertThat(result.ranking()).hasSize(1);
        assertThat(result.ranking().get(0).player().attendanceTotal()).isZero();
        assertThat(result.ranking().get(0).player().winRate()).isNull();
        verifyNoInteractions(attendanceReadPort, eventStatsReadPort,
                groupingReadPort, matchSummaryReadPort);
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<Collection<Long>> captureIds() {
        return ArgumentCaptor.forClass(Collection.class);
    }

    private static PlayerRosterSnapshot rosterPlayer(long id, String skill, int position) {
        return new PlayerRosterSnapshot(id, new BigDecimal(skill), position, null, null,
                LocalDateTime.of(2026, 1, 1, 0, 0));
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

    private static MatchSummarySnapshot summary(long id, Integer scoreHome, Integer scoreAway) {
        LocalDateTime start = LocalDate.of(2026, 10, 5).atTime(10, 0);
        return new MatchSummarySnapshot(id, TEAM_ID, "m" + id, INTERNAL, null,
                start, start.plusHours(2), "venue", null, "2026", "A", "B", 0, null,
                scoreHome, scoreAway, null, FINISHED, null, (int) id, (int) id,
                20, 0, 0);
    }
}
