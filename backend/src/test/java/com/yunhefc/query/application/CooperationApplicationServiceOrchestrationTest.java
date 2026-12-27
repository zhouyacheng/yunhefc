package com.yunhefc.query.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@ExtendWith(MockitoExtension.class)
class CooperationApplicationServiceOrchestrationTest {

    private static final long TEAM_ID = 1L;

    @Mock
    private TeamReadPort teamReadPort;
    @Mock
    private CooperationDataService dataService;
    @Mock
    private CooperationStatsPort statsPort;
    @Mock
    private CooperationSnapshotApplicationService snapshotService;

    @InjectMocks
    private CooperationApplicationService service;

    @Test
    void snapshotHitSkipsRealtimeAggregation() {
        CooperationView cached = new CooperationView(List.of(), List.of(), List.of(), 3, 1);
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(statsPort.read(TEAM_ID)).thenReturn(Optional.of(cached));

        CooperationView view = service.cooperation();

        assertThat(view).isSameAs(cached);
        verify(dataService, never()).compute(any());
        verify(snapshotService, never()).upsert(any(), any(), any());
        verify(statsPort, never()).writeCache(any(), any());
    }

    @Test
    void snapshotMissComputesAndBackfillsStats() {
        CooperationView computed = new CooperationView(List.of(), List.of(), List.of(), 2, 0);
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(statsPort.read(TEAM_ID)).thenReturn(Optional.empty());
        when(dataService.compute(TEAM_ID)).thenReturn(computed);

        CooperationView view = service.cooperation();

        assertThat(view).isSameAs(computed);
        InOrder order = inOrder(snapshotService, statsPort);
        order.verify(snapshotService).upsert(eq(TEAM_ID), eq(computed), any(LocalDateTime.class));
        order.verify(statsPort).writeCache(TEAM_ID, computed);
    }

    @Test
    void backfillFailureDoesNotBreakReadResponse() {
        CooperationView computed = new CooperationView(List.of(), List.of(), List.of(), 1, 0);
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(statsPort.read(TEAM_ID)).thenReturn(Optional.empty());
        when(dataService.compute(TEAM_ID)).thenReturn(computed);
        doThrow(new IllegalStateException("db down"))
                .when(snapshotService).upsert(eq(TEAM_ID), eq(computed), any(LocalDateTime.class));

        CooperationView view = service.cooperation();

        assertThat(view).isSameAs(computed);
        verify(dataService).compute(TEAM_ID);
        verify(statsPort, never()).writeCache(any(), any());
    }

    @Test
    void refreshComputesAndWritesSnapshot() {
        CooperationView computed = new CooperationView(List.of(), List.of(), List.of(), 4, 1);
        when(teamReadPort.currentTeamId()).thenReturn(TEAM_ID);
        when(dataService.compute(TEAM_ID)).thenReturn(computed);

        CooperationView view = service.refresh();

        assertThat(view).isSameAs(computed);
        verify(snapshotService).upsert(eq(TEAM_ID), eq(computed), any(LocalDateTime.class));
        verify(statsPort).writeCache(TEAM_ID, computed);
    }
}
