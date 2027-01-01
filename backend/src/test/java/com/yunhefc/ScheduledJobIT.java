package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.settings.application.ScheduledJobCatalog;
import com.yunhefc.settings.application.ScheduledJobScheduler;
import com.yunhefc.settings.infrastructure.ScheduledJobOverrideApplier;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quartz.CronTrigger;
import org.quartz.Scheduler;
import org.quartz.Trigger;
import org.quartz.TriggerKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

class ScheduledJobIT extends AccountITSupport {

    @Autowired
    private Scheduler scheduler;

    @Autowired
    private Map<String, Trigger> triggerBeans;

    @Autowired
    private ScheduledJobCatalog catalog;

    @Autowired
    private ScheduledJobScheduler gateway;

    @Autowired
    private ScheduledJobOverrideApplier overrideApplier;

    private final Map<String, String> defaultCrons = new HashMap<>();

    @BeforeEach
    void captureDefaultCrons() {
        defaultCrons.clear();
        for (Trigger trigger : triggerBeans.values()) {
            if (trigger instanceof CronTrigger cronTrigger) {
                defaultCrons.put(trigger.getJobKey().getName(), cronTrigger.getCronExpression());
            }
        }
    }

    /** 每个用例结束后把触发器恢复为代码默认 cron 与启用态，避免 QRTZ 状态在测试间泄漏。 */
    @AfterEach
    void restoreSchedulerState() {
        for (Map.Entry<String, String> entry : defaultCrons.entrySet()) {
            try {
                gateway.update(entry.getKey(), entry.getValue(), true);
            } catch (RuntimeException ignored) {
                // 测试环境可能禁用 Outbox 等任务，未注册时无需恢复。
            }
        }
    }

    @Test
    void listsAllBuiltInJobs() throws Exception {
        Cookie admin = bAdminLogin("13900005001");

        mockMvc.perform(get("/api/v1/b/jobs").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(catalog.jobs().size()))
                .andExpect(jsonPath("$.data.items[0].jobName").value("matchAutoStatusJob"))
                .andExpect(jsonPath("$.data.items[0].title").value("比赛状态自动流转"))
                .andExpect(jsonPath("$.data.items[0].cron").value("0 * * * * ?"))
                .andExpect(jsonPath("$.data.items[0].state").value("NORMAL"))
                .andExpect(jsonPath("$.data.items[0].enabled").value(true))
                .andExpect(jsonPath("$.data.items[11].jobName").value("groupingAutoJob"))
                .andExpect(jsonPath("$.data.items[11].cron").value("0 0 12 ? * SAT"))
                .andExpect(jsonPath("$.data.items[12].jobName").value("activityAutoStatusJob"))
                .andExpect(jsonPath("$.data.items[12].cron").value("0 0 * * * ?"));
    }

    @Test
    void patchesCronPersistsOverrideAndReschedules() throws Exception {
        Cookie admin = bAdminLogin("13900005002");
        String cron = "0 30 9 ? * MON";

        mockMvc.perform(patch("/api/v1/b/jobs/matchAutoCreateJob")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cron\":\"" + cron + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.jobName").value("matchAutoCreateJob"))
                .andExpect(jsonPath("$.data.cron").value(cron))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.nextFireTime").isNotEmpty());

        CronTrigger trigger = (CronTrigger) scheduler.getTrigger(
                new TriggerKey("matchAutoCreateTrigger", ScheduledJobCatalog.GROUP));
        assertThat(trigger.getCronExpression()).isEqualTo(cron);
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.cron'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'job.schedule.matchAutoCreateJob'
                """, String.class)).isEqualTo(cron);
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.enabled'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'job.schedule.matchAutoCreateJob'
                """, String.class)).isEqualTo("true");
        assertThat(auditCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT CAST(JSON_EXTRACT(payload_json, '$.targetId') AS SIGNED)
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SCHEDULED_JOB_UPDATE'
                """, Long.class)).isEqualTo(10L);
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SCHEDULED_JOB_UPDATE'
                """, String.class)).isEqualTo("SCHEDULED_JOB");
    }

    @Test
    void disablesAndReenablesJob() throws Exception {
        Cookie admin = bAdminLogin("13900005003");

        patchJob(admin, "{\"enabled\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("PAUSED"))
                .andExpect(jsonPath("$.data.enabled").value(false));

        assertThat(scheduler.getTriggerState(
                new TriggerKey("voteAutoCloseTrigger", ScheduledJobCatalog.GROUP)).name())
                .isEqualTo("PAUSED");

        MvcResult list = mockMvc.perform(get("/api/v1/b/jobs").cookie(admin))
                .andExpect(status().isOk())
                .andReturn();
        java.util.List<String> states = JsonPath.read(
                list.getResponse().getContentAsString(),
                "$.data.items[?(@.jobName == 'voteAutoCloseJob')].state");
        assertThat(states).containsExactly("PAUSED");

        patchJob(admin, "{\"enabled\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("NORMAL"))
                .andExpect(jsonPath("$.data.enabled").value(true));
    }

    @Test
    void rejectsInvalidCronUnknownJobAndEmptyPatch() throws Exception {
        Cookie admin = bAdminLogin("13900005004");

        patchJob(admin, "{\"cron\":\"not a cron\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        patchJob(admin, "{\"cron\":\"* * * * * ?\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        patchJob(admin, "{\"cron\":\"0 0 9 ? * MON 2027\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        patchJob(admin, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(patch("/api/v1/b/jobs/notAJob")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM system_setting
                WHERE team_id = 1 AND setting_key LIKE 'job.schedule.%'
                """, Integer.class)).isZero();
        assertThat(auditCount()).isZero();
    }

    @Test
    void appliesPersistedOverridesOnStartup() throws Exception {
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'job.schedule.matchAutoCreateJob', CAST(? AS JSON), 'JSON')
                """, "{\"cron\":\"0 15 9 ? * MON\",\"enabled\":false}");

        overrideApplier.apply(1L);

        CronTrigger trigger = (CronTrigger) scheduler.getTrigger(
                new TriggerKey("matchAutoCreateTrigger", ScheduledJobCatalog.GROUP));
        assertThat(trigger.getCronExpression()).isEqualTo("0 15 9 ? * MON");
        assertThat(scheduler.getTriggerState(trigger.getKey()).name()).isEqualTo("PAUSED");
    }

    @Test
    void requiresJobManagePermission() throws Exception {
        Cookie player = bLogin("13900005006", "PLAYER");

        mockMvc.perform(get("/api/v1/b/jobs").cookie(player))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    private org.springframework.test.web.servlet.ResultActions patchJob(Cookie admin, String body)
            throws Exception {
        return mockMvc.perform(patch("/api/v1/b/jobs/voteAutoCloseJob")
                .cookie(admin)
                .with(csrf())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private int auditCount() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SCHEDULED_JOB_UPDATE'
                """, Integer.class);
    }
}
