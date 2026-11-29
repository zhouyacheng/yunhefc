package com.yunhefc.vote.infrastructure;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

@Configuration
public class VoteAutoCloseQuartzConfig {

    private static final String EVERY_MINUTE = "0 * * * * ?";

    @Bean
    JobDetail voteAutoCloseJobDetail() {
        return JobBuilder.newJob(VoteAutoCloseJob.class)
                .withIdentity("voteAutoCloseJob", "yunhefc")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger voteAutoCloseTrigger(JobDetail voteAutoCloseJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(voteAutoCloseJobDetail)
                .withIdentity("voteAutoCloseTrigger", "yunhefc")
                .withSchedule(CronScheduleBuilder.cronSchedule(EVERY_MINUTE)
                        .inTimeZone(TimeZone.getTimeZone("Asia/Shanghai"))
                        .withMisfireHandlingInstructionDoNothing())
                .build();
    }
}
