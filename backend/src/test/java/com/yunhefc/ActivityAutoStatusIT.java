package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

import com.yunhefc.activity.application.ActivityAutoStatusApplicationService;
import com.yunhefc.activity.infrastructure.ActivityAutoStatusJob;
import com.yunhefc.activity.infrastructure.TeamActivityMapper;
import com.yunhefc.common.time.ShanghaiTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Trigger;
import org.quartz.TriggerKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

class ActivityAutoStatusIT extends IntegrationTestSupport {

    @Autowired
    private ActivityAutoStatusApplicationService autoStatusService;

    @Autowired
    private ApplicationContext context;

    @MockitoSpyBean
    private TeamActivityMapper teamActivityMapper;

    private final List<Long> createdActivityIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (Long activityId : createdActivityIds) {
            jdbc.update("""
                    DELETE FROM outbox_event
                    WHERE event_type = 'AUDIT_RECORDED' AND aggregate_type = 'AUDIT' AND aggregate_id = ?
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType')) = 'ACTIVITY'
                      AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'ACTIVITY_AUTO_STATUS_CHANGE'
                    """, activityId);
            jdbc.update("DELETE FROM team_activity WHERE id = ?", activityId);
        }
    }

    @Test
    void advancesAtEachTimeBoundary() {
        LocalDateTime now = ShanghaiTime.now();
        Long beforeDeadline = insertActivity("AUTO活动未到截止", 0,
                now.plusSeconds(36_000), now.plusSeconds(43_200), now.plusSeconds(28_800));
        Long afterDeadline = insertActivity("AUTO活动到截止", 0,
                now.plusSeconds(36_000), now.plusSeconds(43_200), now.minusSeconds(3_600));
        Long afterEnd = insertActivity("AUTO活动到结束", 1,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));
        Long catchUp = insertActivity("AUTO活动追平结束", 0,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));
        Long nullEndAfterStart = insertActivity("AUTO活动无结束时间", 1,
                now.minusSeconds(3_600), null, now.plusSeconds(3_600));

        assertThat(autoStatusService.advance()).isEqualTo(4);

        assertState(beforeDeadline, 0, 0);
        assertState(afterDeadline, 1, 1);
        assertState(afterEnd, 2, 1);
        assertState(catchUp, 2, 1);
        assertState(nullEndAfterStart, 2, 1);

        assertThat(autoAuditCount(beforeDeadline)).isZero();
        assertThat(autoAuditCount(afterDeadline)).isEqualTo(1);
        assertThat(autoAuditCount(afterEnd)).isEqualTo(1);
        assertThat(autoAuditCount(catchUp)).isEqualTo(1);
        assertThat(autoAuditCount(nullEndAfterStart)).isEqualTo(1);

        assertThat(auditStatus(afterDeadline, true)).isZero();
        assertThat(auditStatus(afterDeadline, false)).isEqualTo(1);
        assertThat(auditStatus(catchUp, true)).isZero();
        assertThat(auditStatus(catchUp, false)).isEqualTo(2);
        assertThat(auditField(catchUp, "$.action")).isEqualTo("ACTIVITY_AUTO_STATUS_CHANGE");
        assertThat(auditField(catchUp, "$.actorName")).isEqualTo("系统");
        assertThat(auditField(catchUp, "$.targetType")).isEqualTo("ACTIVITY");
        assertThat(auditField(catchUp, "$.targetId")).isEqualTo(String.valueOf(catchUp));
        assertThat(auditFieldType(catchUp, "$.actorUserId")).isEqualTo("NULL");
        assertThat(auditField(catchUp, "$.teamId")).isEqualTo("1");
    }

    @Test
    void skipsCancelledFinishedAndOpenBeforeDeadline() {
        LocalDateTime now = ShanghaiTime.now();
        Long cancelled = insertActivity("AUTO活动跳过取消", 3,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));
        Long finished = insertActivity("AUTO活动跳过结束", 2,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));
        Long openFuture = insertActivity("AUTO活动不变", 0,
                now.plusSeconds(3_600), now.plusSeconds(10_800), now.plusSeconds(14_400));

        assertThat(autoStatusService.advance()).isZero();

        assertState(cancelled, 3, 0);
        assertState(finished, 2, 0);
        assertState(openFuture, 0, 0);
        for (Long activityId : List.of(cancelled, finished, openFuture)) {
            assertThat(autoAuditCount(activityId)).isZero();
        }
    }

    @Test
    void reopenedActivityIsAdvancedAgainOnNextRun() {
        LocalDateTime now = ShanghaiTime.now();
        Long activityId = insertActivity("AUTO活动重开后追平", 2,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));

        // 管理员将已结束活动重新开放为报名中，截止与结束时间均已过：下一次任务直接追平为已结束。
        jdbc.update("UPDATE team_activity SET status = 0, version = version + 1 WHERE id = ?", activityId);
        assertThat(autoStatusService.advance()).isEqualTo(1);
        assertState(activityId, 2, 2);
        assertThat(autoAuditCount(activityId)).isEqualTo(1);
        assertThat(auditStatus(activityId, true)).isZero();
        assertThat(auditStatus(activityId, false)).isEqualTo(2);

        // 再恢复为报名截止（结束时间已过），下一次任务同样置为已结束。
        jdbc.update("UPDATE team_activity SET status = 1, version = version + 1 WHERE id = ?", activityId);
        assertThat(autoStatusService.advance()).isEqualTo(1);
        assertState(activityId, 2, 4);
        assertThat(autoAuditCount(activityId)).isEqualTo(2);
    }

    @Test
    void repeatedRunsHaveNoSideEffects() {
        LocalDateTime now = ShanghaiTime.now();
        Long activityId = insertActivity("AUTO活动幂等", 0,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));

        assertThat(autoStatusService.advance()).isEqualTo(1);
        LocalDateTime firstUpdatedAt = updatedAt(activityId);
        int firstAuditTotal = auditTotal();

        assertThat(autoStatusService.advance()).isZero();
        assertState(activityId, 2, 1);
        assertThat(updatedAt(activityId)).isEqualTo(firstUpdatedAt);
        assertThat(autoAuditCount(activityId)).isEqualTo(1);
        assertThat(auditTotal()).isEqualTo(firstAuditTotal);
    }

    @Test
    void continuesWithOtherActivitiesWhenOneFails() {
        LocalDateTime now = ShanghaiTime.now();
        Long failing = insertActivity("AUTO活动失败隔离1", 0,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));
        Long succeeding = insertActivity("AUTO活动失败隔离2", 0,
                now.minusSeconds(14_400), now.minusSeconds(3_600), now.minusSeconds(60));
        doThrow(new IllegalStateException("boom")).when(teamActivityMapper)
                .selectByIdForUpdate(eq(failing), eq(1L));

        assertThat(autoStatusService.advance()).isEqualTo(1);

        assertState(failing, 0, 0);
        assertThat(autoAuditCount(failing)).isZero();
        assertState(succeeding, 2, 1);
        assertThat(autoAuditCount(succeeding)).isEqualTo(1);
    }

    @Test
    void quartzJobRunsDailyAtMidnight() {
        JobDetail detail = context.getBean("activityAutoStatusJobDetail", JobDetail.class);
        assertThat(detail.getJobClass()).isEqualTo(ActivityAutoStatusJob.class);
        assertThat(detail.getKey()).isEqualTo(JobKey.jobKey("activityAutoStatusJob", "yunhefc"));

        Trigger trigger = context.getBean("activityAutoStatusTrigger", Trigger.class);
        assertThat(trigger).isInstanceOf(CronTrigger.class);
        CronTrigger cronTrigger = (CronTrigger) trigger;
        assertThat(cronTrigger.getCronExpression()).isEqualTo("0 0 0 * * ?");
        assertThat(cronTrigger.getTimeZone().getID()).isEqualTo("Asia/Shanghai");
        assertThat(trigger.getKey())
                .isEqualTo(TriggerKey.triggerKey("activityAutoStatusTrigger", "yunhefc"));
        assertThat(trigger.getJobKey()).isEqualTo(detail.getKey());
    }

    private void assertState(Long activityId, int status, int version) {
        assertThat(jdbc.queryForObject(
                "SELECT status FROM team_activity WHERE id = ?", Integer.class, activityId))
                .isEqualTo(status);
        assertThat(jdbc.queryForObject(
                "SELECT version FROM team_activity WHERE id = ?", Integer.class, activityId))
                .isEqualTo(version);
    }

    private LocalDateTime updatedAt(Long activityId) {
        return jdbc.queryForObject(
                "SELECT updated_at FROM team_activity WHERE id = ?", LocalDateTime.class, activityId);
    }

    private int autoAuditCount(Long activityId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'ACTIVITY_AUTO_STATUS_CHANGE'
                """, Integer.class, activityId);
    }

    private int auditTotal() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_event WHERE event_type = 'AUDIT_RECORDED'", Integer.class);
    }

    private String auditField(Long activityId, String jsonPath) {
        return jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, ?))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'ACTIVITY_AUTO_STATUS_CHANGE'
                ORDER BY id ASC LIMIT 1
                """, String.class, jsonPath, activityId);
    }

    private String auditFieldType(Long activityId, String jsonPath) {
        return jdbc.queryForObject("""
                SELECT JSON_TYPE(JSON_EXTRACT(payload_json, ?))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'ACTIVITY_AUTO_STATUS_CHANGE'
                ORDER BY id ASC LIMIT 1
                """, String.class, jsonPath, activityId);
    }

    private int auditStatus(Long activityId, boolean before) {
        String column = before ? "beforeJson" : "afterJson";
        return jdbc.queryForObject("""
                SELECT JSON_EXTRACT(JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.%s')), '$.status')
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'ACTIVITY_AUTO_STATUS_CHANGE'
                ORDER BY id ASC LIMIT 1
                """.formatted(column), Integer.class, activityId);
    }

    private Long insertActivity(String title, int status, LocalDateTime startAt,
                                LocalDateTime endAt, LocalDateTime signupDeadline) {
        jdbc.update("""
                INSERT INTO team_activity (team_id, title, type, start_at, end_at, signup_deadline,
                                           capacity, family_allowed, location, status, version, created_by)
                VALUES (1, ?, 0, ?, ?, ?, 50, 0, '测试地点', ?, 0, 1)
                """, title, startAt, endAt, signupDeadline, status);
        Long activityId = jdbc.queryForObject(
                "SELECT id FROM team_activity WHERE title = ?", Long.class, title);
        createdActivityIds.add(activityId);
        return activityId;
    }
}
