package com.yunhefc.grouping.infrastructure;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

@Configuration
public class GroupingAutoQuartzConfig {

    private static final String SATURDAY_1200 = "0 0 12 ? * SAT";

    @Bean
    JobDetail groupingAutoJobDetail() {
        return JobBuilder.newJob(GroupingAutoJob.class)
                .withIdentity("groupingAutoJob", "yunhefc")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger groupingAutoTrigger(JobDetail groupingAutoJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(groupingAutoJobDetail)
                .withIdentity("groupingAutoTrigger", "yunhefc")
                .withSchedule(CronScheduleBuilder.cronSchedule(SATURDAY_1200)
                        .inTimeZone(TimeZone.getTimeZone("Asia/Shanghai"))
                        // 周六停机时恢复后补跑一次；已开赛或已有分组的比赛会被跳过。
                        .withMisfireHandlingInstructionFireAndProceed())
                .build();
    }
}
