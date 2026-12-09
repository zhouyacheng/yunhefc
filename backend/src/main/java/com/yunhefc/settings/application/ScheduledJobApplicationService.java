package com.yunhefc.settings.application;

import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.security.CurrentUser;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJob;
import com.yunhefc.settings.dto.ScheduledJobDtos.ScheduledJobUpdateRequest;
import lombok.RequiredArgsConstructor;
import org.quartz.CronExpression;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/**
 * 定时任务调度（P-209）：编辑 cron、启用/停用内置任务，写覆盖配置与审计。
 */
@Service
@RequiredArgsConstructor
public class ScheduledJobApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobApplicationService.class);
    private static final long MIN_INTERVAL_MILLIS = 60_000L;

    private final ScheduledJobCatalog catalog;
    private final ScheduledJobScheduler gateway;
    private final ScheduledJobOverrideWriter writer;

    @Transactional(readOnly = true)
    public List<ScheduledJob> list() {
        return gateway.list();
    }

    public ScheduledJob update(String jobName, ScheduledJobUpdateRequest request) {
        ScheduledJobCatalog.JobDefinition definition = catalog.find(jobName).orElseThrow(
                () -> new BusinessException(ErrorCode.NOT_FOUND, "定时任务不存在：" + jobName));
        if (request == null || (request.cron() == null && request.enabled() == null)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "至少提供 cron 或 enabled");
        }
        if (request.cron() != null && !definition.cronEditable()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "该任务不支持编辑 cron");
        }
        String cron = request.cron() == null ? null : request.cron().trim();
        if (cron != null) {
            validateCron(cron);
        }

        AuthPrincipal actor = CurrentUser.principal();
        ScheduledJob before = gateway.view(jobName);
        gateway.update(jobName, cron, request.enabled());
        ScheduledJob after = gateway.view(jobName);
        try {
            writer.persist(actor.teamId(), actor.userId(), definition.id(), jobName, before, after);
        } catch (RuntimeException ex) {
            // 覆盖配置/审计落库失败时尽量把调度恢复原状；恢复失败不掩盖原始异常。
            try {
                gateway.update(jobName, before.cron(), before.enabled());
            } catch (RuntimeException revertEx) {
                log.warn("恢复定时任务调度失败，jobName={}", jobName, revertEx);
            }
            throw ex;
        }
        return after;
    }

    private void validateCron(String cron) {
        if (cron.isEmpty() || cron.trim().split("\\s+").length != 6
                || !CronExpression.isValidExpression(cron)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "cron 表达式不合法（必须为 6 段）");
        }
        CronExpression expression;
        try {
            expression = new CronExpression(cron);
        } catch (java.text.ParseException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "cron 表达式不合法");
        }
        expression.setTimeZone(TimeZone.getTimeZone(ShanghaiTime.ZONE));
        Date first = expression.getNextValidTimeAfter(ShanghaiTime.toDate(ShanghaiTime.now()));
        if (first == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "cron 表达式不会触发");
        }
        Date second = expression.getNextValidTimeAfter(first);
        if (second != null && second.getTime() - first.getTime() < MIN_INTERVAL_MILLIS) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "cron 执行间隔不能小于 1 分钟");
        }
    }

}
