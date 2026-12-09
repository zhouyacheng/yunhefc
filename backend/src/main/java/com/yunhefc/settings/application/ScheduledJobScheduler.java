package com.yunhefc.settings.application;

import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJob;

import java.util.List;

/** 内置任务调度端口；infrastructure 用 Quartz 实现（P-209）。 */
public interface ScheduledJobScheduler {

    List<ScheduledJob> list();

    ScheduledJob view(String jobName);

    void update(String jobName, String cron, Boolean enabled);
}
