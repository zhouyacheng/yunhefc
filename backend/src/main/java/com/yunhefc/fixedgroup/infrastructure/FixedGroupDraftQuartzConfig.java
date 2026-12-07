package com.yunhefc.fixedgroup.infrastructure;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

@Configuration
public class FixedGroupDraftQuartzConfig {

    private static final String QUARTER_DRAFT_CRON = "0 0 0 15 3,6,9,12 ?";

    @Bean
    JobDetail fixedGroupDraftJobDetail() {
        return JobBuilder.newJob(FixedGroupDraftJob.class)
                .withIdentity("fixedGroupDraftJob", "yunhefc")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger fixedGroupDraftTrigger(JobDetail fixedGroupDraftJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(fixedGroupDraftJobDetail)
                .withIdentity("fixedGroupDraftTrigger", "yunhefc")
                .withSchedule(CronScheduleBuilder.cronSchedule(QUARTER_DRAFT_CRON)
                        .inTimeZone(TimeZone.getTimeZone("Asia/Shanghai"))
                        // 停机错过 15 日后应在启动时补跑一次，而不是跳过整个季度。
                        .withMisfireHandlingInstructionFireAndProceed())
                .build();
    }
}
