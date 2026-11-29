package com.yunhefc.vote.infrastructure;

import com.yunhefc.vote.application.VoteAutoCloseApplicationService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

@DisallowConcurrentExecution
public class VoteAutoCloseJob extends QuartzJobBean {

    private VoteAutoCloseApplicationService autoCloseService;

    @Autowired
    public void setAutoCloseService(VoteAutoCloseApplicationService autoCloseService) {
        this.autoCloseService = autoCloseService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) throws JobExecutionException {
        autoCloseService.closeExpired();
    }
}
