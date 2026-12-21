package com.yunhefc.query.infrastructure;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

@Configuration
public class CooperationStatsQuartzConfig {

    private static final String EVERY_FIVE_MINUTES = "0 0/5 * * * ?";

    @Bean
    JobDetail cooperationStatsJobDetail() {
        return JobBuilder.newJob(CooperationStatsJob.class)
                .withIdentity("cooperationStatsJob", "yunhefc")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger cooperationStatsTrigger(JobDetail cooperationStatsJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(cooperationStatsJobDetail)
                .withIdentity("cooperationStatsTrigger", "yunhefc")
                .withSchedule(CronScheduleBuilder.cronSchedule(EVERY_FIVE_MINUTES)
                        .inTimeZone(TimeZone.getTimeZone("Asia/Shanghai"))
                        .withMisfireHandlingInstructionDoNothing())
                .build();
    }
}
