package com.yunhefc.grouping.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yunhefc.contracts.match.MatchReadPort;
import com.yunhefc.contracts.match.MatchSnapshot;
import com.yunhefc.contracts.settings.AutoGroupingSettingsPort;
import com.yunhefc.contracts.team.TeamReadPort;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

class GroupingAutoApplicationServiceTest {

    private final TeamReadPort teamReadPort = mock(TeamReadPort.class);
    private final AutoGroupingSettingsPort settingsPort = mock(AutoGroupingSettingsPort.class);
    private final MatchReadPort matchReadPort = mock(MatchReadPort.class);
    private final GroupingApplicationService groupingService = mock(GroupingApplicationService.class);
    private final GroupingAutoApplicationService service = new GroupingAutoApplicationService(
            teamReadPort, settingsPort, matchReadPort, groupingService);

    @Test
    void continuesWithRemainingMatchesWhenOneFails() {
        when(teamReadPort.currentTeamId()).thenReturn(1L);
        when(settingsPort.isEnabled(1L)).thenReturn(true);
        when(matchReadPort.findLockedInternalMatches(eq(1L), any(LocalDateTime.class)))
                .thenReturn(List.of(snapshot(11L), snapshot(12L)));
        when(groupingService.autoGenerateForLockedMatch(11L, 1L))
                .thenThrow(new IllegalStateException("boom"));
        when(groupingService.autoGenerateForLockedMatch(12L, 1L)).thenReturn(true);

        assertThat(service.generateLockedMatches()).isEqualTo(1);

        verify(groupingService).autoGenerateForLockedMatch(11L, 1L);
        verify(groupingService).autoGenerateForLockedMatch(12L, 1L);
    }

    @Test
    void switchOffSkipsWithoutScanningMatches() {
        when(teamReadPort.currentTeamId()).thenReturn(1L);
        when(settingsPort.isEnabled(1L)).thenReturn(false);

        assertThat(service.generateLockedMatches()).isZero();

        verifyNoInteractions(matchReadPort, groupingService);
    }

    private static MatchSnapshot snapshot(Long matchId) {
        return new MatchSnapshot(matchId, 1L, "自动分组", null, null, null, null,
                null, null, null, null, 2, null, null, null, "2026", 1, null,
                true, null, null);
    }
}
