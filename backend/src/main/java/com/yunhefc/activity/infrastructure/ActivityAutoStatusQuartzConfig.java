package com.yunhefc.activity.infrastructure;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

@Configuration
public class ActivityAutoStatusQuartzConfig {

    private static final String DAILY_MIDNIGHT = "0 0 0 * * ?";

    @Bean
    JobDetail activityAutoStatusJobDetail() {
        return JobBuilder.newJob(ActivityAutoStatusJob.class)
                .withIdentity("activityAutoStatusJob", "yunhefc")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger activityAutoStatusTrigger(JobDetail activityAutoStatusJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(activityAutoStatusJobDetail)
                .withIdentity("activityAutoStatusTrigger", "yunhefc")
                .withSchedule(CronScheduleBuilder.cronSchedule(DAILY_MIDNIGHT)
                        .inTimeZone(TimeZone.getTimeZone("Asia/Shanghai"))
                        .withMisfireHandlingInstructionDoNothing())
                .build();
    }
}
