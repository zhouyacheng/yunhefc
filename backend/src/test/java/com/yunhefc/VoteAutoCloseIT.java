package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.vote.application.VoteAutoCloseApplicationService;
import com.yunhefc.vote.infrastructure.VoteAutoCloseJob;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Trigger;
import org.quartz.TriggerKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.LocalDateTime;

/**
 * 截止自动终态（04 §5.37，仿比赛自动锁定）：条件更新置已结束、无通知、幂等可重跑，任务按分钟注册。
 */
class VoteAutoCloseIT extends IntegrationTestSupport {

    @Autowired
    private VoteAutoCloseApplicationService autoCloseService;

    @Autowired
    private ApplicationContext context;

    @Test
    void closesExpiredVotesOnly() {
        LocalDateTime now = ShanghaiTime.now();
        Long expired = insertVote("自动截止-进行中", now.minusSeconds(60), 0);
        Long dueNow = insertVote("自动截止-恰好到点", now, 0);
        Long future = insertVote("自动截止-未到期", now.plusDays(1), 0);
        Long cancelled = insertVote("自动截止-已取消", now.minusDays(1), 2);

        assertThat(autoCloseService.closeExpired()).isEqualTo(2);

        assertStatus(expired, 1);
        assertStatus(dueNow, 1);
        assertStatus(future, 0);
        assertStatus(cancelled, 2);
        assertThat(version(expired)).isEqualTo(1);
        assertThat(version(future)).isZero();
        assertThat(version(cancelled)).isZero();
        assertThat(notificationCount()).isZero();
    }

    @Test
    void repeatedRunsHaveNoSideEffects() {
        LocalDateTime now = ShanghaiTime.now();
        Long expired = insertVote("自动截止-幂等", now.minusSeconds(60), 0);

        assertThat(autoCloseService.closeExpired()).isEqualTo(1);
        LocalDateTime firstUpdatedAt = jdbc.queryForObject(
                "SELECT updated_at FROM vote WHERE id = ?", LocalDateTime.class, expired);

        assertThat(autoCloseService.closeExpired()).isZero();
        assertStatus(expired, 1);
        assertThat(version(expired)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT updated_at FROM vote WHERE id = ?", LocalDateTime.class, expired))
                .isEqualTo(firstUpdatedAt);
        assertThat(notificationCount()).isZero();
    }

    @Test
    void quartzJobRunsEveryMinute() {
        JobDetail detail = context.getBean("voteAutoCloseJobDetail", JobDetail.class);
        assertThat(detail.getJobClass()).isEqualTo(VoteAutoCloseJob.class);
        assertThat(detail.getKey()).isEqualTo(JobKey.jobKey("voteAutoCloseJob", "yunhefc"));

        Trigger trigger = context.getBean("voteAutoCloseTrigger", Trigger.class);
        assertThat(trigger).isInstanceOf(CronTrigger.class);
        assertThat(((CronTrigger) trigger).getCronExpression()).isEqualTo("0 * * * * ?");
        assertThat(trigger.getKey()).isEqualTo(TriggerKey.triggerKey("voteAutoCloseTrigger", "yunhefc"));
        assertThat(trigger.getJobKey()).isEqualTo(detail.getKey());
    }

    private Long insertVote(String title, LocalDateTime deadlineAt, int status) {
        jdbc.update("""
                INSERT INTO vote (team_id, title, description, max_choices, deadline_at,
                    status, created_by, version)
                VALUES (1, ?, '', 1, ?, ?, 1, 0)
                """, title, deadlineAt, status);
        return jdbc.queryForObject("SELECT id FROM vote WHERE title = ?", Long.class, title);
    }

    private void assertStatus(Long voteId, int status) {
        assertThat(jdbc.queryForObject(
                "SELECT status FROM vote WHERE id = ?", Integer.class, voteId)).isEqualTo(status);
    }

    private int version(Long voteId) {
        return jdbc.queryForObject(
                "SELECT version FROM vote WHERE id = ?", Integer.class, voteId);
    }

    private int notificationCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE type IN (15, 16)", Integer.class);
    }
}
