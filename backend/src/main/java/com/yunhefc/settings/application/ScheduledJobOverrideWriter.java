package com.yunhefc.settings.application;

import com.yunhefc.audit.application.AuditRecorder;
import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJob;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 定时任务覆盖配置与审计的同一事务写入；Quartz 调度变更在事务外执行（P-209）。
 */
@Service
@RequiredArgsConstructor
public class ScheduledJobOverrideWriter {

    private final ScheduledJobOverrideStore overrides;
    private final AuditRecorder auditRecorder;

    @Transactional
    public void persist(Long teamId, Long userId, long targetId, String jobName,
                        ScheduledJob before, ScheduledJob after) {
        overrides.save(teamId, jobName, after.cron(), after.enabled(), userId);
        auditRecorder.recordCurrent("SCHEDULED_JOB_UPDATE", "SCHEDULED_JOB", targetId,
                snapshot(before), snapshot(after));
    }

    private Map<String, Object> snapshot(ScheduledJob job) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("jobName", job.jobName());
        snapshot.put("cron", job.cron());
        snapshot.put("enabled", job.enabled());
        return snapshot;
    }
}
