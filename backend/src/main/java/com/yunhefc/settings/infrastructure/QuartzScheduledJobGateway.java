package com.yunhefc.settings.infrastructure;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.settings.application.ScheduledJobCatalog;
import com.yunhefc.settings.application.ScheduledJobScheduler;
import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJob;
import lombok.RequiredArgsConstructor;
import org.quartz.CronScheduleBuilder;
import org.quartz.CronTrigger;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/**
 * 内置任务调度适配：读取触发状态，改 cron、暂停/恢复触发器（P-209）。
 */
@Component
@RequiredArgsConstructor
public class QuartzScheduledJobGateway implements ScheduledJobScheduler {

    private static final Logger log = LoggerFactory.getLogger(QuartzScheduledJobGateway.class);

    private final Scheduler scheduler;
    private final ScheduledJobCatalog catalog;

    @Override
    public List<ScheduledJob> list() {
        return catalog.jobs().stream().map(this::view).toList();
    }

    @Override
    public ScheduledJob view(String jobName) {
        ScheduledJobCatalog.JobDefinition definition = catalog.find(jobName)
                .orElseThrow(() -> notFound(jobName));
        return view(definition);
    }

    @Override
    public void update(String jobName, String cron, Boolean enabled) {
        try {
            JobKey jobKey = jobKey(jobName);
            Trigger trigger = findTrigger(jobKey);
            if (trigger == null) {
                throw notFound(jobName);
            }
            if (cron != null && !(trigger instanceof CronTrigger)) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "该任务不支持编辑 cron");
            }
            Trigger.TriggerState before = scheduler.getTriggerState(trigger.getKey());
            if (cron != null && !cron.equals(((CronTrigger) trigger).getCronExpression())) {
                scheduler.rescheduleJob(trigger.getKey(), rebuild((CronTrigger) trigger, cron));
            }
            boolean targetEnabled = enabled != null
                    ? enabled
                    : before != Trigger.TriggerState.PAUSED;
            if (targetEnabled) {
                scheduler.resumeTrigger(trigger.getKey());
            } else {
                scheduler.pauseTrigger(trigger.getKey());
            }
        } catch (SchedulerException ex) {
            log.error("更新定时任务失败，jobName={}", jobName, ex);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "更新定时任务失败", ex);
        }
    }

    private ScheduledJob view(ScheduledJobCatalog.JobDefinition definition) {
        try {
            JobKey jobKey = jobKey(definition.jobName());
            JobDetail detail = scheduler.getJobDetail(jobKey);
            Trigger trigger = findTrigger(jobKey);
            if (detail == null || trigger == null) {
                return missingView(definition);
            }
            CronTrigger cronTrigger = trigger instanceof CronTrigger cron ? cron : null;
            Trigger.TriggerState state = scheduler.getTriggerState(trigger.getKey());
            return new ScheduledJob(
                    definition.jobName(),
                    definition.title(),
                    definition.description(),
                    detail.getJobClass().getSimpleName(),
                    cronTrigger == null ? null : cronTrigger.getCronExpression(),
                    cronTrigger == null ? ShanghaiTime.ZONE.getId() : cronTrigger.getTimeZone().getID(),
                    state.name(),
                    stateLabel(state),
                    state != Trigger.TriggerState.PAUSED,
                    format(trigger.getNextFireTime()),
                    format(trigger.getPreviousFireTime()),
                    definition.cronEditable());
        } catch (SchedulerException ex) {
            log.error("读取定时任务失败，jobName={}", definition.jobName(), ex);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "读取定时任务失败", ex);
        }
    }

    private ScheduledJob missingView(ScheduledJobCatalog.JobDefinition definition) {
        return new ScheduledJob(
                definition.jobName(),
                definition.title(),
                definition.description(),
                fallbackJobClass(definition.jobName()),
                null,
                ShanghaiTime.ZONE.getId(),
                Trigger.TriggerState.NONE.name(),
                stateLabel(Trigger.TriggerState.NONE),
                false,
                null,
                null,
                definition.cronEditable());
    }

    private Trigger findTrigger(JobKey jobKey) throws SchedulerException {
        Trigger fallback = null;
        for (Trigger trigger : scheduler.getTriggersOfJob(jobKey)) {
            if (trigger instanceof CronTrigger) {
                return trigger;
            }
            if (fallback == null) {
                fallback = trigger;
            }
        }
        return fallback;
    }

    /** 改 cron 时保留原触发器的 misfire 策略与优先级，避免重启后的补跑口径变化。 */
    private Trigger rebuild(CronTrigger old, String cron) {
        CronScheduleBuilder schedule = CronScheduleBuilder.cronSchedule(cron)
                .inTimeZone(TimeZone.getTimeZone(ShanghaiTime.ZONE));
        int misfire = old.getMisfireInstruction();
        if (misfire == CronTrigger.MISFIRE_INSTRUCTION_FIRE_ONCE_NOW) {
            schedule.withMisfireHandlingInstructionFireAndProceed();
        } else if (misfire == CronTrigger.MISFIRE_INSTRUCTION_DO_NOTHING) {
            schedule.withMisfireHandlingInstructionDoNothing();
        } else if (misfire == CronTrigger.MISFIRE_INSTRUCTION_IGNORE_MISFIRE_POLICY) {
            schedule.withMisfireHandlingInstructionIgnoreMisfires();
        }
        return TriggerBuilder.newTrigger()
                .withIdentity(old.getKey())
                .forJob(old.getJobKey())
                .withDescription(old.getDescription())
                .withPriority(old.getPriority())
                .withSchedule(schedule)
                .build();
    }

    /** 未注册任务仅用于展示；已注册任务优先使用 JobDetail 的实际类名。 */
    private static String fallbackJobClass(String jobName) {
        return Character.toUpperCase(jobName.charAt(0)) + jobName.substring(1);
    }

    private JobKey jobKey(String jobName) {
        return JobKey.jobKey(jobName, ScheduledJobCatalog.GROUP);
    }

    private BusinessException notFound(String jobName) {
        return new BusinessException(ErrorCode.NOT_FOUND, "定时任务不存在：" + jobName);
    }

    private static String format(Date date) {
        return date == null ? null : ShanghaiTime.formatIso(ShanghaiTime.fromDate(date));
    }

    private static String stateLabel(Trigger.TriggerState state) {
        return switch (state) {
            case NORMAL -> "正常";
            case PAUSED -> "已停用";
            case BLOCKED -> "阻塞";
            case ERROR -> "异常";
            case COMPLETE -> "已完成";
            case NONE -> "未注册";
        };
    }

}
