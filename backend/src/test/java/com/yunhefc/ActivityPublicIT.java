package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yunhefc.activity.application.ActivityApplicationService;
import com.yunhefc.activity.dto.ActivityDtos.ActivitySignupRequest;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.security.AuthPrincipal;
import com.yunhefc.infra.lock.RedisLock;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

class ActivityPublicIT extends ActivityITSupport {

    private static final String SHARE_AUDIT_FILTER = """
            FROM outbox_event
            WHERE event_type = 'AUDIT_RECORDED'
              AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = ?
              AND JSON_EXTRACT(payload_json, '$.targetId') = ?
            """;

    @Autowired
    private RedisLock redisLock;

    @Autowired
    private ActivityApplicationService activityService;

    @Test
    void listAppliesScopeFiltersAndSort() throws Exception {
        Long pastId = insertActivity("历史聚餐", pastAt(30, 18), 0, 10, pastAt(30, 17), 1);
        Long futureId = insertActivity("未来聚餐", futureAt(30, 18), 0, 10, futureAt(30, 17), 1);
        Long latestId = insertActivity("最近已结束", futureAt(31, 18), 2, 10, futureAt(31, 17), 1);
        Long cancelledId = insertActivity("更早已取消", pastAt(60, 18), 3, 10, pastAt(60, 17), 1);
        insertActivity("他队活动", futureAt(90, 18), 0, 10, futureAt(90, 17), 2);

        // P-117：最近活动 = 所有报名中活动（含开始时间已过），按开始时间倒序分页。
        mockMvc.perform(get("/api/v1/c/activities").param("scope", "latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(futureId))
                .andExpect(jsonPath("$.data.items[1].id").value(pastId))
                .andExpect(jsonPath("$.data.items[0].status").value(0));

        mockMvc.perform(get("/api/v1/c/activities").param("scope", "latest").param("status", "3"))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(0));

        mockMvc.perform(get("/api/v1/c/activities").param("scope", "latest")
                        .param("page", "2").param("pageSize", "10"))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(0));

        // P-126：已结束活动 = 已结束 + 已取消，按状态而非时间过滤（未来已结束也包含）。
        mockMvc.perform(get("/api/v1/c/activities").param("scope", "finished"))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(latestId))
                .andExpect(jsonPath("$.data.items[1].id").value(cancelledId))
                .andExpect(jsonPath("$.data.items[0].status").value(2))
                .andExpect(jsonPath("$.data.items[1].status").value(3));

        mockMvc.perform(get("/api/v1/c/activities").param("scope", "finished").param("status", "2"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(latestId));
        mockMvc.perform(get("/api/v1/c/activities").param("scope", "finished").param("status", "0"))
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/v1/c/activities").param("scope", "history"))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(pastId))
                .andExpect(jsonPath("$.data.items[1].id").value(cancelledId));

        mockMvc.perform(get("/api/v1/c/activities"))
                .andExpect(jsonPath("$.data.total").value(4))
                .andExpect(jsonPath("$.data.items[0].id").value(latestId))
                .andExpect(jsonPath("$.data.items[1].id").value(futureId))
                .andExpect(jsonPath("$.data.items[2].id").value(pastId))
                .andExpect(jsonPath("$.data.items[3].id").value(cancelledId));

        mockMvc.perform(get("/api/v1/c/activities").param("sort", "startAt:asc"))
                .andExpect(jsonPath("$.data.items[0].id").value(cancelledId))
                .andExpect(jsonPath("$.data.items[1].id").value(pastId))
                .andExpect(jsonPath("$.data.items[2].id").value(futureId))
                .andExpect(jsonPath("$.data.items[3].id").value(latestId));

        mockMvc.perform(get("/api/v1/c/activities").param("type", "0").param("page", "2")
                        .param("pageSize", "10"))
                .andExpect(jsonPath("$.data.total").value(4))
                .andExpect(jsonPath("$.data.items.length()").value(0));
        mockMvc.perform(get("/api/v1/c/activities").param("pageSize", "2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mockMvc.perform(get("/api/v1/c/activities").param("scope", "upcoming"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/activities").param("sort", "id:asc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/c/activities").param("type", "9"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/c/activities").param("status", "9"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/c/activities").param("page", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listFiltersByMonthAndDateRange() throws Exception {
        LocalDate base = ShanghaiTime.now().toLocalDate().plusMonths(6).withDayOfMonth(10);
        LocalDate nextMonth = base.plusMonths(1);
        Long inMonthId = insertActivity("本月活动", base.atTime(18, 0).toString(), 0, 10,
                base.atTime(17, 0).toString(), 1);
        Long finishedInMonthId = insertActivity("本月已结束", base.plusDays(1).atTime(18, 0).toString(), 2, 10,
                base.plusDays(1).atTime(17, 0).toString(), 1);
        Long nextMonthId = insertActivity("次月活动", nextMonth.atTime(18, 0).toString(), 0, 10,
                nextMonth.atTime(17, 0).toString(), 1);
        String month = YearMonth.from(base).toString();

        mockMvc.perform(get("/api/v1/c/activities").param("month", month))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(finishedInMonthId))
                .andExpect(jsonPath("$.data.items[1].id").value(inMonthId));

        mockMvc.perform(get("/api/v1/c/activities")
                        .param("startDate", base.toString())
                        .param("endDate", nextMonth.toString()))
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.items[0].id").value(nextMonthId));

        // 单日范围按自然日包含当天。
        mockMvc.perform(get("/api/v1/c/activities")
                        .param("startDate", base.toString())
                        .param("endDate", base.toString()))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(inMonthId));

        // 时间条件与 scope/type/status 叠加。
        mockMvc.perform(get("/api/v1/c/activities").param("month", month)
                        .param("scope", "latest"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(inMonthId));
        mockMvc.perform(get("/api/v1/c/activities").param("month", month)
                        .param("status", "2"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(finishedInMonthId));
        mockMvc.perform(get("/api/v1/c/activities").param("month", month)
                        .param("type", "1"))
                .andExpect(jsonPath("$.data.total").value(0));

        // 同时提供月份与日期范围时取交集。
        mockMvc.perform(get("/api/v1/c/activities").param("month", month)
                        .param("startDate", nextMonth.toString())
                        .param("endDate", nextMonth.toString()))
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/v1/c/activities").param("month", month)
                        .param("startDate", base.toString())
                        .param("endDate", base.toString()))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(inMonthId));

        for (String invalid : List.of("2026-13", "1999-12", "2101-01")) {
            mockMvc.perform(get("/api/v1/c/activities").param("month", invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
        mockMvc.perform(get("/api/v1/c/activities").param("startDate", base.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
        mockMvc.perform(get("/api/v1/c/activities")
                        .param("startDate", nextMonth.toString())
                        .param("endDate", base.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void latestTieBreakerMatchesListOrder() throws Exception {
        String start = futureAt(30, 18);
        insertActivity("同时间A", start, 0, 10, futureAt(30, 17), 1);
        Long newer = insertActivity("同时间B", start, 0, 10, futureAt(30, 17), 1);

        mockMvc.perform(get("/api/v1/c/activities").param("scope", "latest"))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(newer));
        mockMvc.perform(get("/api/v1/c/activities"))
                .andExpect(jsonPath("$.data.items[0].id").value(newer))
                .andExpect(jsonPath("$.data.items[1].id").value(newer - 1));
    }

    @Test
    void detailExcludesRosterAndReturnsMySignup() throws Exception {
        Long activityId = insertActivity("详情活动", futureAt(30, 18), 0, 1,
                futureAt(30, 17), 1);
        createPlayerUser("13900002101", "详情报名者", 811, 1);
        Long playerId = playerId("13900002101");
        jdbc.update("""
                INSERT INTO activity_signup (activity_id, player_id, with_family, family_note, status)
                VALUES (?, ?, 1, '一位家属', 0)
                """, activityId, playerId);
        Cookie player = cLogin("13900002101", "Passw0rd!");

        mockMvc.perform(get("/api/v1/c/activities/" + activityId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signupCount").value(1))
                .andExpect(jsonPath("$.data.signupOpen").value(false))
                .andExpect(jsonPath("$.data.signups").doesNotExist())
                .andExpect(jsonPath("$.data.mySignup").value((Object) null));

        mockMvc.perform(get("/api/v1/c/activities/" + activityId).cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mySignup.playerId").value(playerId))
                .andExpect(jsonPath("$.data.mySignup.withFamily").value(true))
                .andExpect(jsonPath("$.data.mySignup.familyNote").value("一位家属"));

        mockMvc.perform(get("/api/v1/c/activities/" + activityId + "/signups"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/c/activities/" + activityId + "/signups").cookie(player))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.items[0].playerName").value("详情报名者"))
                .andExpect(jsonPath("$.data.items[0].playerNo").value(811))
                .andExpect(jsonPath("$.data.items[0].status").value(0))
                .andExpect(jsonPath("$.data.items[0].statusLabel").value("CONFIRMED"));
    }

    @Test
    void detailExposesVersionAndAdminCanChangeStatus() throws Exception {
        Cookie admin = bAdminLogin("13900002111");
        Cookie cAdmin = cLogin("13900002111", "Admin123!");
        Long activityId = activityId(createActivity(admin, "C 端改状态", futureAt(30, 18), 4));

        mockMvc.perform(get("/api/v1/c/activities/" + activityId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(0));
        mockMvc.perform(get("/api/v1/c/activities").param("scope", "latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].version").value(0));

        createPlayerUser("13900002112", "普通球员", 812, 1);
        Cookie player = cLogin("13900002112", "Passw0rd!");
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":1,\"version\":0}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":1,\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.version").value(1));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":2,\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901))
                .andExpect(jsonPath("$.data.currentVersion").value(1));

        // 取消原因可选（P-120）。
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":3,\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(3))
                .andExpect(jsonPath("$.data.version").value(2));

        // 报名截止可恢复为报名中（P-111）。
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":0,\"version\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.version").value(3));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":2,\"version\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":3,\"version\":4,\"reason\":\"结束不可取消\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40917));

        // 已结束可重新开放为报名中（P-110）。
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":0,\"version\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.version").value(5));

        // 已取消可恢复为报名中/报名截止，但不可变为已结束（P-114）。
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":3,\"version\":5,\"reason\":\"场地停业\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(3));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":2,\"version\":6}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40917));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/status")
                        .cookie(cAdmin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":1,\"version\":6}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.version").value(7));
    }

    @Test
    void listAndDetailExposePagedEnvelopeAndEnumLabels() throws Exception {
        Long activityId = insertActivity("标签活动", futureAt(30, 18), 0, 5,
                futureAt(30, 17), 1);
        String imageKey = "activity/12/01JABCDEFGHJKMNPQRSTVWXYZ0.png";
        jdbc.update("""
                UPDATE team_activity SET type = 2, status = 1 WHERE id = ?
                """, activityId);
        jdbc.update("""
                INSERT INTO activity_image (activity_id, image_key, sort_no)
                VALUES (?, ?, 0)
                """, activityId, imageKey);
        createPlayerUser("13900002161", "标签报名者", 816, 1);
        Long playerId = playerId("13900002161");
        jdbc.update("""
                INSERT INTO activity_signup (activity_id, player_id, status) VALUES (?, ?, 0)
                """, activityId, playerId);
        Cookie player = cLogin("13900002161", "Passw0rd!");

        mockMvc.perform(get("/api/v1/c/activities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.items[0].type").value(2))
                .andExpect(jsonPath("$.data.items[0].typeLabel").value("OTHER"))
                .andExpect(jsonPath("$.data.items[0].status").value(1))
                .andExpect(jsonPath("$.data.items[0].statusLabel").value("SIGNUP_CLOSED"))
                .andExpect(jsonPath("$.data.items[0].signupCount").value(1))
                .andExpect(jsonPath("$.data.items[0].signupOpen").value(false))
                .andExpect(jsonPath("$.data.items[0].familyAllowed").value(true))
                .andExpect(jsonPath("$.data.items[0].locationImageUrls[0]")
                        .value("mock://oss/" + imageKey))
                .andExpect(jsonPath("$.data.items[0].mySignup").value((Object) null));

        mockMvc.perform(get("/api/v1/c/activities").cookie(player))
                .andExpect(jsonPath("$.data.items[0].mySignup.playerId").value(playerId));

        mockMvc.perform(get("/api/v1/c/activities/" + activityId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.typeLabel").value("OTHER"))
                .andExpect(jsonPath("$.data.statusLabel").value("SIGNUP_CLOSED"))
                .andExpect(jsonPath("$.data.locationImageUrls[0]").value("mock://oss/" + imageKey));
    }

    @Test
    void signupAndCancelReplayStoredResponses() throws Exception {
        Long activityId = insertActivity("幂等报名", futureAt(30, 18), 0, 2,
                futureAt(30, 17), 1);
        createPlayerUser("13900002171", "幂等报名者", 817, 1);
        Cookie player = cLogin("13900002171", "Passw0rd!");
        String signupKey = idemKey();
        String body = "{\"withFamily\":true,\"familyNote\":\"带一位家属\"}";

        MvcResult first = mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", signupKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signup.withFamily").value(true))
                .andReturn();
        Long signupId = JsonPath.<Number>read(
                first.getResponse().getContentAsString(), "$.data.signup.id").longValue();

        MvcResult replay = mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", signupKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(JsonPath.<Number>read(
                replay.getResponse().getContentAsString(), "$.data.signup.id").longValue())
                .isEqualTo(signupId);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM activity_signup WHERE activity_id = ? AND status = 0
                """, Integer.class, activityId)).isEqualTo(1);

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", signupKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));

        String cancelKey = idemKey();
        mockMvc.perform(delete("/api/v1/c/activities/" + activityId + "/signups/me")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", cancelKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelled").value(true));
        mockMvc.perform(delete("/api/v1/c/activities/" + activityId + "/signups/me")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", cancelKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelled").value(true));
        mockMvc.perform(delete("/api/v1/c/activities/" + activityId + "/signups/me")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelled").value(false));
    }

    @Test
    void signupRejectsFamilyWhenActivityDisallowsIt() throws Exception {
        Long activityId = insertActivity("不带家属活动", futureAt(30, 18), 0, 2,
                futureAt(30, 17), 1);
        jdbc.update("UPDATE team_activity SET family_allowed = 0 WHERE id = ?", activityId);
        createPlayerUser("13900002119", "家属测试", 819, 1);
        Cookie player = cLogin("13900002119", "Passw0rd!");

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":true,\"familyNote\":\"带家属\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.data.details.withFamily").exists());

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signup.withFamily").value(false));

        // 已报名优先于家属门禁：重复提交仍返回 40916，而不是 40001。
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40916));
    }

    @Test
    void signupRejectsDuplicateFullClosedAndPastDeadline() throws Exception {
        Long activityId = insertActivity("报名活动", futureAt(30, 18), 0, 1,
                futureAt(30, 17), 1);
        createPlayerUser("13900002111", "报名甲", 812, 1);
        createPlayerUser("13900002112", "报名乙", 813, 1);
        Cookie first = cLogin("13900002111", "Passw0rd!");
        Cookie second = cLogin("13900002112", "Passw0rd!");

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(first).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":true,\"familyNote\":\"带孩子\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.signup.status").value(0))
                .andExpect(jsonPath("$.data.signup.playerName").value("报名甲"))
                .andExpect(jsonPath("$.data.signup.withFamily").value(true));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(first).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40916));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(second).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40918));

        mockMvc.perform(delete("/api/v1/c/activities/" + activityId + "/signups/me")
                        .cookie(first).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelled").value(true));
        mockMvc.perform(delete("/api/v1/c/activities/" + activityId + "/signups/me")
                        .cookie(first).with(csrf())
                        .header("Idempotency-Key", idemKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelled").value(false));

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(second).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isOk());

        jdbc.update("UPDATE team_activity SET status = 1 WHERE id = ?", activityId);
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(first).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40917));

        Long pastId = insertActivity("截止活动", futureAt(30, 18), 0, 10,
                pastAt(60, 17), 1);
        mockMvc.perform(post("/api/v1/c/activities/" + pastId + "/signups")
                        .cookie(first).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40917));
    }

    @Test
    void pendingAccountCanReadPublicActivities() throws Exception {
        Long activityId = insertActivity("待审核可读", futureAt(30, 18), 0, 10,
                futureAt(30, 17), 1);
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 0)", "13900002141");
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                userId("13900002141"), roleId("GUEST"));
        Cookie pending = cLogin("13900002141", "Passw0rd!");

        mockMvc.perform(get("/api/v1/c/activities").cookie(pending))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/c/activities/" + activityId).cookie(pending))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(activityId));
        mockMvc.perform(get("/api/v1/c/activities/" + activityId + "/signups").cookie(pending))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40303));
    }

    @Test
    void guestTypePlayerCannotSignup() throws Exception {
        Long activityId = insertActivity("外挂禁报", futureAt(30, 18), 0, 10,
                futureAt(30, 17), 1);
        createPlayerUser("13900002121", "外挂球员", 814, 0);
        Cookie guest = cLogin("13900002121", "Passw0rd!");

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                        .cookie(guest).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"withFamily\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    void signupReturnsBusyWhenLockIsHeld() throws Exception {
        Long activityId = insertActivity("锁活动", futureAt(30, 18), 0, 10,
                futureAt(30, 17), 1);
        createPlayerUser("13900002131", "锁球员", 815, 1);
        Cookie player = cLogin("13900002131", "Passw0rd!");
        String key = RedisLock.KEY_PREFIX + "activity:" + activityId + ":signup";
        String token = redisLock.tryLock(key, Duration.ofSeconds(30));
        try {
            mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/signups")
                            .cookie(player).with(csrf())
                            .header("Idempotency-Key", idemKey())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"withFamily\":false}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(40919));
        } finally {
            redisLock.unlock(key, token);
        }
    }

    @Test
    void concurrentSignupsNeverOversell() throws Exception {
        Long activityId = insertActivity("并发活动", futureAt(30, 18), 0, 1,
                futureAt(30, 17), 1);
        // 预热事务、连接池与锁路径，避免冷启动耗时把并发请求推到重试上限。
        Long warmupActivityId = insertActivity("预热活动", futureAt(31, 18), 0, 10,
                futureAt(31, 17), 1);
        createPlayerUser("13900002299", "预热球员", 819, 1);
        SecurityContextHolder.getContext()
                .setAuthentication(authenticated(userId("13900002299")));
        try {
            activityService.signup(warmupActivityId, new ActivitySignupRequest(false, null));
        } finally {
            SecurityContextHolder.clearContext();
        }

        List<Long> userIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String phone = "139000022%02d".formatted(i);
            createPlayerUser(phone, "并发球员" + i, 820 + i, 1);
            userIds.add(userId(phone));
        }

        ExecutorService executor = Executors.newFixedThreadPool(userIds.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ErrorCode>> results = new ArrayList<>();
        for (int index = 0; index < userIds.size(); index++) {
            Long userId = userIds.get(index);
            int delayMillis = index * 20;
            results.add(executor.submit(() -> {
                SecurityContextHolder.getContext().setAuthentication(authenticated(userId));
                start.await();
                // 20ms 错峰模拟真实请求到达：完全同时到达会耗尽 3×50ms 重试预算并得到 40919。
                Thread.sleep(delayMillis);
                try {
                    activityService.signup(activityId, new ActivitySignupRequest(false, null));
                    return null;
                } catch (BusinessException ex) {
                    return ex.errorCode();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }));
        }
        start.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        int success = 0;
        int full = 0;
        for (Future<ErrorCode> result : results) {
            ErrorCode code = result.get();
            if (code == null) {
                success++;
            } else {
                assertThat(code).isEqualTo(ErrorCode.ACTIVITY_FULL);
                full++;
            }
        }
        assertThat(success).isEqualTo(1);
        assertThat(full).isEqualTo(9);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM activity_signup WHERE activity_id = ? AND status = 0",
                Integer.class, activityId)).isEqualTo(1);
    }

    @Test
    void simultaneousSignupsNeverOversell() throws Exception {
        Long activityId = insertActivity("同时并发活动", futureAt(30, 18), 0, 1,
                futureAt(30, 17), 1);
        List<Long> userIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String phone = "139000024%02d".formatted(i);
            createPlayerUser(phone, "同时球员" + i, 850 + i, 1);
            userIds.add(userId(phone));
        }

        ExecutorService executor = Executors.newFixedThreadPool(userIds.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ErrorCode>> results = new ArrayList<>();
        for (Long userId : userIds) {
            results.add(executor.submit(() -> {
                SecurityContextHolder.getContext().setAuthentication(authenticated(userId));
                start.await();
                try {
                    activityService.signup(activityId, new ActivitySignupRequest(false, null));
                    return null;
                } catch (BusinessException ex) {
                    return ex.errorCode();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }));
        }
        start.countDown();
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();

        int success = 0;
        for (Future<ErrorCode> result : results) {
            ErrorCode code = result.get();
            if (code == null) {
                success++;
            } else {
                // 完全同时到达可能耗尽 3×50ms 重试预算（40919），但绝不能超卖。
                assertThat(code).isIn(ErrorCode.ACTIVITY_FULL, ErrorCode.ACTIVITY_SIGNUP_BUSY);
            }
        }
        assertThat(success).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM activity_signup WHERE activity_id = ? AND status = 0",
                Integer.class, activityId)).isEqualTo(1);
    }

    @Test
    void activityInviteCreatesExpiringTokenAndResolvesPublicly() throws Exception {
        Long activityId = insertActivity("邀请聚餐", futureAt(30, 18), 0, 10, futureAt(30, 17), 1);
        createPlayerUser("13900002511", "活动邀请员", 863, 1);
        Cookie player = cLogin("13900002511", "Passw0rd!");

        MvcResult created = mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/invites")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\":7}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inviteUrl").value(
                        org.hamcrest.Matchers.matchesPattern(".*/invite/[0-9a-f]{32}$")))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.expiresAt").isNotEmpty())
                .andReturn();
        String token = JsonPath.read(created.getResponse().getContentAsString(), "$.data.token");
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT type, activity_id, inviter_user_id, max_uses, used_count
                FROM invite_link WHERE token_hash = SHA2(?, 256)
                """, token);
        assertThat(((Number) row.get("type")).intValue()).isEqualTo(2);
        assertThat(((Number) row.get("activity_id")).longValue()).isEqualTo(activityId);
        assertThat(((Number) row.get("inviter_user_id")).longValue())
                .isEqualTo(userId("13900002511"));
        assertThat(row.get("max_uses")).isNull();
        assertThat(((Number) row.get("used_count")).intValue()).isZero();

        mockMvc.perform(get("/api/v1/c/invites/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value(2))
                .andExpect(jsonPath("$.data.activityId").value(activityId))
                .andExpect(jsonPath("$.data.maxUses").value((Object) null))
                .andExpect(jsonPath("$.data.usedCount").value(0))
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.exhausted").value(false))
                .andExpect(jsonPath("$.data.inviter.name").value("活动邀请员"))
                .andExpect(jsonPath("$.data.activity.id").value(activityId))
                .andExpect(jsonPath("$.data.activity.title").value("邀请聚餐"))
                .andExpect(jsonPath("$.data.activity.typeLabel").value("DINNER"))
                .andExpect(jsonPath("$.data.activity.capacity").value(10))
                .andExpect(jsonPath("$.data.activity.signupCount").value(0))
                .andExpect(jsonPath("$.data.activity.statusLabel").value("SIGNUP_OPEN"));

        // 活动邀请无需接受（含无球员档案账号），也不可作为注册邀请使用。
        mockMvc.perform(post("/api/v1/c/invites/" + token + "/accept").cookie(player).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40910));
        insertUser("13900002515", "GUEST");
        Cookie noPlayer = cLogin("13900002515", "Passw0rd!");
        mockMvc.perform(post("/api/v1/c/invites/" + token + "/accept").cookie(noPlayer).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40910));
        mockMvc.perform(post("/api/v1/c/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"13900002516","code":"123456","password":"Passw0rd!",
                                 "name":"注册校验","position":2,"inviteToken":"%s"}
                                """.formatted(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40910));

        // 过期后按 expires_at 即时判定为已过期。
        jdbc.update("UPDATE invite_link SET expires_at = DATE_SUB(NOW(3), INTERVAL 1 DAY) "
                + "WHERE token_hash = SHA2(?, 256)", token);
        mockMvc.perform(get("/api/v1/c/invites/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));
    }

    @Test
    void activityInviteValidatesInputAccountAndActivity() throws Exception {
        Long activityId = insertActivity("邀请校验", futureAt(30, 18), 0, 10, futureAt(30, 17), 1);
        Long otherTeamActivityId = insertActivity("他队邀请校验", futureAt(30, 18), 0, 10,
                futureAt(30, 17), 2);
        createPlayerUser("13900002512", "活动邀请校验员", 864, 1);
        Cookie player = cLogin("13900002512", "Passw0rd!");

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/invites")
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\":7}"))
                .andExpect(status().isUnauthorized());

        for (String body : List.of("{\"expiresInDays\":0}", "{\"expiresInDays\":31}")) {
            mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/invites")
                            .cookie(player).with(csrf())
                            .header("Idempotency-Key", idemKey())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }

        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 0)", "13900002513");
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                userId("13900002513"), roleId("GUEST"));
        Cookie pending = cLogin("13900002513", "Passw0rd!");
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/invites")
                        .cookie(pending).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\":7}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40303));

        mockMvc.perform(post("/api/v1/c/activities/" + otherTeamActivityId + "/invites")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\":7}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(post("/api/v1/c/activities/999999/invites")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\":7}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        jdbc.update("UPDATE team_activity SET is_deleted = 1 WHERE id = ?", activityId);
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/invites")
                        .cookie(player).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expiresInDays\":7}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        // B11 创建不支持活动邀请（INV-05 type=2）。
        Cookie admin = bAdminLogin("13900002517");
        mockMvc.perform(post("/api/v1/b/invites")
                        .cookie(admin).with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void shareRecordsAuditForLoggedInUser() throws Exception {
        Long activityId = insertActivity("分享聚餐", futureAt(30, 18), 0, 10, futureAt(30, 17), 1);
        createPlayerUser("13900002501", "分享球员", 860, 1);
        Long userId = userId("13900002501");
        Cookie player = cLogin("13900002501", "Passw0rd!");

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share")
                        .cookie(player).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shared").value(true));

        Map<String, Object> audit = latestShareAudit(activityId);
        assertThat(((Number) audit.get("actor_user_id")).longValue()).isEqualTo(userId);
        assertThat(audit.get("actor_name")).isEqualTo("分享球员");
        assertThat(audit.get("target_type")).isEqualTo(ActivityApplicationService.AUDIT_TARGET_ACTIVITY);
        assertThat(((Number) audit.get("target_id")).longValue()).isEqualTo(activityId);
        assertThat(audit.get("before_type")).isEqualTo("NULL");
        assertThat(audit.get("after_title")).isEqualTo("分享聚餐");
        assertThat(((Number) audit.get("after_type")).intValue()).isZero();
        assertThat(((Number) audit.get("after_status")).intValue()).isZero();
        assertThat(ShanghaiTime.parseLenient((String) audit.get("operate_at")))
                .isBetween(ShanghaiTime.now().minusMinutes(5), ShanghaiTime.now());

        // 任意活动状态均可分享；每次分享逐条记录，不幂等去重。
        jdbc.update("UPDATE team_activity SET status = 2 WHERE id = ?", activityId);
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share")
                        .cookie(player).with(csrf()))
                .andExpect(status().isOk());
        jdbc.update("UPDATE team_activity SET status = 3 WHERE id = ?", activityId);
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share")
                        .cookie(player).with(csrf()))
                .andExpect(status().isOk());
        assertThat(shareAuditCount(activityId)).isEqualTo(3);
    }

    @Test
    void shareRequiresLoginAndRejectsPendingOrMissingActivity() throws Exception {
        Long activityId = insertActivity("分享校验", futureAt(30, 18), 0, 10, futureAt(30, 17), 1);
        Long otherTeamActivityId = insertActivity("他队分享", futureAt(30, 18), 0, 10,
                futureAt(30, 17), 2);

        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share").with(csrf()))
                .andExpect(status().isUnauthorized());

        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 0)", "13900002502");
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)",
                userId("13900002502"), roleId("GUEST"));
        Cookie pending = cLogin("13900002502", "Passw0rd!");
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share")
                        .cookie(pending).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40303));

        // 服务层兜底：待审核主体绕过过滤器时仍按 40303 拒绝，不误报账号已注销。
        AuthPrincipal pendingPrincipal = new AuthPrincipal(userId("13900002502"), "13900002502", 0, 1L,
                "待审核", Set.of("GUEST"), Set.of());
        assertShareRejectsAs(pendingPrincipal, activityId, ErrorCode.ACCOUNT_PENDING);

        createPlayerUser("13900002503", "分享校验员", 861, 1);
        Cookie player = cLogin("13900002503", "Passw0rd!");
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share").cookie(player))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/c/activities/" + otherTeamActivityId + "/share")
                        .cookie(player).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
        mockMvc.perform(post("/api/v1/c/activities/999999/share")
                        .cookie(player).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        jdbc.update("UPDATE team_activity SET is_deleted = 1 WHERE id = ?", activityId);
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share")
                        .cookie(player).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        assertThat(shareAuditCount(activityId)).isZero();
        assertThat(shareAuditCount(otherTeamActivityId)).isZero();
    }

    @Test
    void shareRejectsDisabledAccount() throws Exception {
        Long activityId = insertActivity("注销分享", futureAt(30, 18), 0, 10, futureAt(30, 17), 1);
        createPlayerUser("13900002504", "注销分享员", 862, 1);
        Long playerUserId = userId("13900002504");
        Cookie player = cLogin("13900002504", "Passw0rd!");
        jdbc.update("UPDATE app_user SET status = 2 WHERE phone = ?", "13900002504");

        // 会话过滤器已拒绝已注销账号（40101），不会进入接口。
        mockMvc.perform(post("/api/v1/c/activities/" + activityId + "/share")
                        .cookie(player).with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        assertThat(shareAuditCount(activityId)).isZero();

        // 服务层兜底：即使竞争窗口内已加载的 DISABLED 主体到达应用服务也拒绝写审计。
        AuthPrincipal disabled = new AuthPrincipal(playerUserId, "13900002504", 2, 1L, "注销分享员",
                Set.of("PLAYER"), Set.of());
        assertShareRejectsAs(disabled, activityId, ErrorCode.ACCOUNT_DISABLED);
        assertThat(shareAuditCount(activityId)).isZero();
    }

    private void assertShareRejectsAs(AuthPrincipal principal, Long activityId, ErrorCode expected) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        try {
            assertThatThrownBy(() -> activityService.share(activityId))
                    .isInstanceOf(BusinessException.class)
                    .extracting(ex -> ((BusinessException) ex).errorCode())
                    .isEqualTo(expected);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Map<String, Object> latestShareAudit(Long activityId) {
        String select = """
                SELECT CAST(JSON_EXTRACT(payload_json, '$.actorUserId') AS SIGNED) AS actor_user_id,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.actorName')) AS actor_name,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType')) AS target_type,
                       CAST(JSON_EXTRACT(payload_json, '$.targetId') AS SIGNED) AS target_id,
                       JSON_TYPE(JSON_EXTRACT(payload_json, '$.beforeJson')) AS before_type,
                       JSON_UNQUOTE(JSON_EXTRACT(JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')), '$.title')) AS after_title,
                       CAST(JSON_EXTRACT(JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')), '$.type') AS SIGNED) AS after_type,
                       CAST(JSON_EXTRACT(JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')), '$.status') AS SIGNED) AS after_status,
                       JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.operateAt')) AS operate_at
                """;
        return jdbc.queryForMap(select + SHARE_AUDIT_FILTER + "ORDER BY id DESC LIMIT 1\n",
                ActivityApplicationService.AUDIT_ACTION_SHARE, activityId);
    }

    private int shareAuditCount(Long activityId) {
        return jdbc.queryForObject("SELECT COUNT(*) " + SHARE_AUDIT_FILTER,
                Integer.class, ActivityApplicationService.AUDIT_ACTION_SHARE, activityId);
    }

    private static UsernamePasswordAuthenticationToken authenticated(Long userId) {
        AuthPrincipal principal = new AuthPrincipal(
                userId, "13900000000", 1, 1L, "并发球员",
                Set.of("PLAYER"), Set.of("activity:signup:own", "activity:view:any"));
        return new UsernamePasswordAuthenticationToken(principal, null,
                List.of(new SimpleGrantedAuthority("activity:signup:own")));
    }

}
