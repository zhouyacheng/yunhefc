package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.match.infrastructure.MatchAutoCreateJob;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * 自动创建周赛任务的注册与 cron：每周一 09:00（Asia/Shanghai），错过时补跑一次，禁止并发执行。
 */
class MatchAutoCreateQuartzIT extends IntegrationTestSupport {

    @Autowired
    @Qualifier("matchAutoCreateJobDetail")
    private JobDetail jobDetail;

    @Autowired
    @Qualifier("matchAutoCreateTrigger")
    private Trigger trigger;

    @Test
    void registersWeeklyAutoCreateMatchJob() {
        assertThat(jobDetail.getJobClass()).isEqualTo(MatchAutoCreateJob.class);
        assertThat(MatchAutoCreateJob.class.isAnnotationPresent(DisallowConcurrentExecution.class))
                .isTrue();
        assertThat(jobDetail.getKey().getName()).isEqualTo("matchAutoCreateJob");

        CronTrigger cronTrigger = (CronTrigger) trigger;
        assertThat(cronTrigger.getCronExpression()).isEqualTo("0 0 9 ? * MON");
        assertThat(cronTrigger.getTimeZone().getID()).isEqualTo("Asia/Shanghai");
        assertThat(cronTrigger.getMisfireInstruction())
                .isEqualTo(CronTrigger.MISFIRE_INSTRUCTION_FIRE_ONCE_NOW);
        assertThat(cronTrigger.getJobKey()).isEqualTo(jobDetail.getKey());
    }
}
