package com.yunhefc.match.infrastructure;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.TimeZone;

@Configuration
public class MatchAutoCreateQuartzConfig {

    private static final String MONDAY_0900 = "0 0 9 ? * MON";

    @Bean
    JobDetail matchAutoCreateJobDetail() {
        return JobBuilder.newJob(MatchAutoCreateJob.class)
                .withIdentity("matchAutoCreateJob", "yunhefc")
                .storeDurably()
                .build();
    }

    @Bean
    Trigger matchAutoCreateTrigger(JobDetail matchAutoCreateJobDetail) {
        return TriggerBuilder.newTrigger()
                .forJob(matchAutoCreateJobDetail)
                .withIdentity("matchAutoCreateTrigger", "yunhefc")
                .withSchedule(CronScheduleBuilder.cronSchedule(MONDAY_0900)
                        .inTimeZone(TimeZone.getTimeZone("Asia/Shanghai"))
                        // 周一停机时恢复后补跑一次；是否创建由服务层按开赛时间与去重再判定。
                        .withMisfireHandlingInstructionFireAndProceed())
                .build();
    }
}
