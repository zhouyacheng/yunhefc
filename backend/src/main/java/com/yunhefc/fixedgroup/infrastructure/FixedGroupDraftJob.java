package com.yunhefc.fixedgroup.infrastructure;

import com.yunhefc.fixedgroup.application.FixedGroupDraftApplicationService;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

/**
 * 季度固定小组草稿生成：每季度前一个月 15 日 00:00 检查下一自然季度是否已有周期。
 */
@DisallowConcurrentExecution
public class FixedGroupDraftJob extends QuartzJobBean {

    private FixedGroupDraftApplicationService draftService;

    @Autowired
    public void setDraftService(FixedGroupDraftApplicationService draftService) {
        this.draftService = draftService;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) throws JobExecutionException {
        draftService.generateDraft(null);
    }
}
