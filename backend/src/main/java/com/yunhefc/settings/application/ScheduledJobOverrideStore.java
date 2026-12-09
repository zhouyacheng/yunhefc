package com.yunhefc.settings.application;

import java.util.Map;

/** 内置任务 cron/启停覆盖配置端口（P-209）。 */
public interface ScheduledJobOverrideStore {

    record JobOverride(String cron, boolean enabled) {
    }

    Map<String, JobOverride> loadAll(Long teamId);

    void save(Long teamId, String jobName, String cron, boolean enabled, Long updatedBy);
}
