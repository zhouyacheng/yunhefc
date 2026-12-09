package com.yunhefc.match.infrastructure;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.match.application.MatchAutoCreationApplicationService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

import java.time.LocalDate;
import java.util.Date;

/**
 * 每周一 09:00 创建本周六的队内赛；补跑使用计划触发日，避免跨天漂移。
 */
@DisallowConcurrentExecution
public class MatchAutoCreateJob extends QuartzJobBean {

    private static final Logger log = LoggerFactory.getLogger(MatchAutoCreateJob.class);

    private MatchAutoCreationApplicationService autoCreationService;

    @Autowired
    public void setAutoCreationService(MatchAutoCreationApplicationService autoCreationService) {
        this.autoCreationService = autoCreationService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) throws JobExecutionException {
        Date scheduledFireTime = context.getScheduledFireTime();
        LocalDate fireDate = scheduledFireTime == null
                ? LocalDate.now(ShanghaiTime.ZONE)
                : scheduledFireTime.toInstant().atZone(ShanghaiTime.ZONE).toLocalDate();
        boolean created = autoCreationService.createForWeek(fireDate);
        log.info("MatchAutoCreateJob finished, fireDate={}, created={}", fireDate, created);
    }
}
