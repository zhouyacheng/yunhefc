package com.yunhefc.query.infrastructure;

import com.yunhefc.query.application.CooperationApplicationService;
import com.yunhefc.query.dto.CooperationDtos.CooperationView;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

@DisallowConcurrentExecution
public class CooperationStatsJob extends QuartzJobBean {

    private static final Logger log = LoggerFactory.getLogger(CooperationStatsJob.class);

    private CooperationApplicationService cooperationService;

    @Autowired
    public void setCooperationService(CooperationApplicationService cooperationService) {
        this.cooperationService = cooperationService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) {
        try {
            CooperationView view = cooperationService.refresh();
            log.debug("cooperation stats refresh finished, players={}, totalAssists={}",
                    view.players().size(), view.totalAssists());
        } catch (RuntimeException ex) {
            // 失败只告警不抛出：保留上一次统计表与缓存快照，下一轮继续全量重试。
            log.error("cooperation stats refresh failed, previous snapshot retained", ex);
        }
    }
}
