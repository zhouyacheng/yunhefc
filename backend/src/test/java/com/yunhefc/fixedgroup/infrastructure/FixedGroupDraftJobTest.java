package com.yunhefc.fixedgroup.infrastructure;

import com.yunhefc.fixedgroup.application.FixedGroupDraftApplicationService;
import org.junit.jupiter.api.Test;
import org.quartz.JobExecutionContext;

import java.time.Instant;
import java.util.Date;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FixedGroupDraftJobTest {

    private final FixedGroupDraftApplicationService draftService =
            mock(FixedGroupDraftApplicationService.class);
    private final FixedGroupDraftJob job = new FixedGroupDraftJob();

    @Test
    void derivesTargetQuarterFromScheduledFireTimeNotActualRunTime() throws Exception {
        job.setDraftService(draftService);
        JobExecutionContext context = mock(JobExecutionContext.class);
        // 计划触发：2026-12-15 00:00 Asia/Shanghai；即使实际补跑晚于季度边界，仍生成 2027Q1。
        when(context.getScheduledFireTime())
                .thenReturn(Date.from(Instant.parse("2026-12-14T16:00:00Z")));

        job.executeInternal(context);

        verify(draftService).generateDraft("2027Q1");
    }

    @Test
    void derivesNextQuarterAcrossYearBoundary() throws Exception {
        job.setDraftService(draftService);
        JobExecutionContext context = mock(JobExecutionContext.class);
        when(context.getScheduledFireTime())
                .thenReturn(Date.from(Instant.parse("2027-12-14T16:00:00Z")));

        job.executeInternal(context);

        verify(draftService).generateDraft("2028Q1");
    }

    @Test
    void fallsBackToNextQuarterWhenScheduledTimeMissing() throws Exception {
        job.setDraftService(draftService);
        JobExecutionContext context = mock(JobExecutionContext.class);
        when(context.getScheduledFireTime()).thenReturn(null);

        job.executeInternal(context);

        verify(draftService).generateDraft(null);
    }
}
