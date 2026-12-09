package com.yunhefc.settings.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 定时任务接口对象（05 §3.12 JOB-01/JOB-02）。
 */
public final class ScheduledJobDtos {

    private ScheduledJobDtos() {
    }

    public record ScheduledJob(
            String jobName,
            String title,
            String description,
            String jobClass,
            String cron,
            String timeZone,
            String state,
            String stateLabel,
            boolean enabled,
            String nextFireTime,
            String previousFireTime,
            boolean cronEditable) {
    }

    public record ScheduledJobList(List<ScheduledJob> items) {
    }

    public record ScheduledJobUpdateRequest(@Size(max = 120) String cron, Boolean enabled) {
    }
}
