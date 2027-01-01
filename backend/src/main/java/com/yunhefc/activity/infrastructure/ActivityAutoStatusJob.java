package com.yunhefc.activity.infrastructure;

import com.yunhefc.activity.application.ActivityAutoStatusApplicationService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

@DisallowConcurrentExecution
public class ActivityAutoStatusJob extends QuartzJobBean {

    private ActivityAutoStatusApplicationService autoStatusService;

    @Autowired
    public void setAutoStatusService(ActivityAutoStatusApplicationService autoStatusService) {
        this.autoStatusService = autoStatusService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) throws JobExecutionException {
        autoStatusService.advance();
    }
}
