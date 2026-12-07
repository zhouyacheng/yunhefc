package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.fixedgroup.infrastructure.FixedGroupDraftJob;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * 季度固定小组草稿任务的注册与 cron：3/6/9/12 月 15 日 00:00（Asia/Shanghai），
 * 停机错过时启动补跑一次，禁止并发执行。
 */
class FixedGroupQuartzIT extends IntegrationTestSupport {

    @Autowired
    @Qualifier("fixedGroupDraftJobDetail")
    private JobDetail jobDetail;

    @Autowired
    @Qualifier("fixedGroupDraftTrigger")
    private Trigger trigger;

    @Test
    void registersQuarterlyDraftJob() {
        assertThat(jobDetail.getJobClass()).isEqualTo(FixedGroupDraftJob.class);
        assertThat(FixedGroupDraftJob.class.isAnnotationPresent(DisallowConcurrentExecution.class))
                .isTrue();
        assertThat(jobDetail.getKey().getName()).isEqualTo("fixedGroupDraftJob");

        CronTrigger cronTrigger = (CronTrigger) trigger;
        assertThat(cronTrigger.getCronExpression()).isEqualTo("0 0 0 15 3,6,9,12 ?");
        assertThat(cronTrigger.getTimeZone().getID()).isEqualTo("Asia/Shanghai");
        assertThat(cronTrigger.getMisfireInstruction())
                .isEqualTo(CronTrigger.MISFIRE_INSTRUCTION_FIRE_ONCE_NOW);
        assertThat(cronTrigger.getJobKey()).isEqualTo(jobDetail.getKey());
    }
}
