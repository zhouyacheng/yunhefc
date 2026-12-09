package com.yunhefc.settings.infrastructure;

import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.settings.application.ScheduledJobCatalog;
import com.yunhefc.settings.application.ScheduledJobOverrideStore;
import com.yunhefc.settings.application.ScheduledJobScheduler;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.quartz.QuartzProperties;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 启动时把 system_setting 中的 cron/启停覆盖重新应用到 Quartz。
 * <p>
 * spring.quartz.overwrite-existing-jobs=true 会在每次启动用代码注册的触发器覆盖数据库中的
 * cron 与暂停状态，因此必须在 Quartz 启动后重新应用管理员配置；startup-delay 留出该窗口。
 */
@Component
@RequiredArgsConstructor
public class ScheduledJobOverrideApplier implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobOverrideApplier.class);

    private final TeamReadPort teamReadPort;
    private final ScheduledJobCatalog catalog;
    private final ScheduledJobOverrideStore overrides;
    private final ScheduledJobScheduler gateway;
    private final QuartzProperties quartzProperties;

    @Override
    public void run(ApplicationArguments args) {
        if (!quartzProperties.isAutoStartup()) {
            return;
        }
        try {
            apply(teamReadPort.currentTeamId());
        } catch (RuntimeException ex) {
            log.warn("应用定时任务覆盖配置失败，保持代码默认调度", ex);
        }
    }

    /** 独立方法便于集成测试直接调用；单个任务失败不影响其余任务。 */
    public void apply(Long teamId) {
        Map<String, ScheduledJobOverrideStore.JobOverride> saved = overrides.loadAll(teamId);
        int applied = 0;
        for (ScheduledJobCatalog.JobDefinition job : catalog.jobs()) {
            ScheduledJobOverrideStore.JobOverride override = saved.get(job.jobName());
            if (override == null) {
                continue;
            }
            try {
                gateway.update(job.jobName(), override.cron(), override.enabled());
                applied++;
            } catch (RuntimeException ex) {
                log.error("应用定时任务覆盖配置失败，jobName={}", job.jobName(), ex);
            }
        }
        if (applied > 0) {
            log.info("已应用 {} 个定时任务覆盖配置", applied);
        }
    }
}
