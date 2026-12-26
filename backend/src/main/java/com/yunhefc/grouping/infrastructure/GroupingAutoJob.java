package com.yunhefc.grouping.infrastructure;

import com.yunhefc.grouping.application.GroupingAutoApplicationService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

/**
 * 每周六 12:00 为已锁定且未开赛的队内赛/训练赛自动生成并保存分组。
 */
@DisallowConcurrentExecution
public class GroupingAutoJob extends QuartzJobBean {

    private static final Logger log = LoggerFactory.getLogger(GroupingAutoJob.class);

    private GroupingAutoApplicationService autoGroupingService;

    @Autowired
    public void setAutoGroupingService(GroupingAutoApplicationService autoGroupingService) {
        this.autoGroupingService = autoGroupingService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) throws JobExecutionException {
        int generated = autoGroupingService.generateLockedMatches();
        log.debug("GroupingAutoJob finished, generated={}", generated);
    }
}
