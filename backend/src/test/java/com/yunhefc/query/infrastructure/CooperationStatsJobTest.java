package com.yunhefc.query.infrastructure;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yunhefc.query.application.CooperationApplicationService;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.quartz.JobExecutionContext;

import java.util.List;

@ExtendWith(MockitoExtension.class)
class CooperationStatsJobTest {

    @Mock
    private CooperationApplicationService cooperationService;

    @Test
    void executeRefreshesSnapshot() {
        when(cooperationService.refresh())
                .thenReturn(new CooperationView(List.of(), List.of(), List.of(), 1, 0));
        CooperationStatsJob job = job();

        job.executeInternal(mock(JobExecutionContext.class));

        verify(cooperationService).refresh();
    }

    @Test
    void executeRetainsPreviousSnapshotWhenRefreshFails() {
        when(cooperationService.refresh()).thenThrow(new IllegalStateException("db down"));
        CooperationStatsJob job = job();

        assertThatCode(() -> job.executeInternal(mock(JobExecutionContext.class)))
                .doesNotThrowAnyException();
        verify(cooperationService).refresh();
    }

    private CooperationStatsJob job() {
        CooperationStatsJob job = new CooperationStatsJob();
        job.setCooperationService(cooperationService);
        return job;
    }
}
