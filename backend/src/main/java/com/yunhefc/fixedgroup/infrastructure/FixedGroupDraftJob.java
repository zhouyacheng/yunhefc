package com.yunhefc.fixedgroup.infrastructure;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.fixedgroup.application.FixedGroupDraftApplicationService;
import com.yunhefc.fixedgroup.domain.FixedGroupWindow;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.quartz.QuartzJobBean;

import java.time.LocalDate;
import java.util.Date;

/**
 * 季度固定小组草稿生成：每季度前一个月 15 日 00:00 检查下一自然季度是否已有周期。
 *
 * <p>补跑按 Quartz 的 <b>计划</b>触发时间推导目标季度，而不是按实际执行时间：
 * 停机跨过季度边界后恢复时，仍生成原计划季度，避免跳过整个季度。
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
        Date scheduledFireTime = context.getScheduledFireTime();
        if (scheduledFireTime == null) {
            draftService.generateDraft(null);
            return;
        }
        LocalDate fireDate = scheduledFireTime.toInstant()
                .atZone(ShanghaiTime.ZONE).toLocalDate();
        draftService.generateDraft(FixedGroupWindow.ofStatsDate(fireDate).quarter());
    }
}
