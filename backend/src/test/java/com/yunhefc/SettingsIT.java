package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import com.yunhefc.common.time.ShanghaiTime;

class SettingsIT extends IntegrationTestSupport {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Test
    void returnsEffectiveDefaultsWhenRowsAreMissingOrUnparseable() throws Exception {
        jdbc.update("DELETE FROM system_setting");
        Cookie admin = adminLogin("13900003001");

        expectDefaults(get("/api/v1/b/settings").cookie(admin));

        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'registration.maxPlayers', JSON_QUOTE('abc'), 'NUMBER')
                """);

        expectDefaults(get("/api/v1/b/settings").cookie(admin));
    }

    @Test
    void patchMergesSubsetAndPersistsJsonNumbers() throws Exception {
        Cookie admin = adminLogin("13900003002");

        patchSettings(admin, "{\"settings\":{\"maxGuests\":6}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.maxGuests").value(6))
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(30));

        patchSettings(admin, "{\"settings\":{\"maxPlayers\":42}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(42))
                .andExpect(jsonPath("$.data.settings.maxGuests").value(6))
                .andExpect(jsonPath("$.data.settings.maxWaitlist").value(2));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM system_setting WHERE team_id = 1",
                Integer.class)).isGreaterThanOrEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM system_setting
                WHERE team_id = 1 AND setting_key LIKE 'grouping.%' AND is_deleted = 0
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(setting_value)
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'registration.maxPlayers'
                """, String.class)).isEqualTo("INTEGER");
        assertThat(jdbc.queryForObject("""
                SELECT CAST(setting_value AS SIGNED)
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'registration.maxPlayers'
                """, Integer.class)).isEqualTo(42);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM system_setting
                WHERE team_id = 1 AND value_type = 'NUMBER' AND is_deleted = 0
                AND setting_key LIKE 'registration.%'
                """, Integer.class)).isEqualTo(3);
    }

    @Test
    void emptyPatchKeepsCurrentValuesAndIsAccepted() throws Exception {
        Cookie admin = adminLogin("13900003003");

        patchSettings(admin, "{\"settings\":{}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(30))
                .andExpect(jsonPath("$.data.settings.maxGuests").value(4));
    }

    @Test
    void rejectsMissingSettingsBody() throws Exception {
        Cookie admin = adminLogin("13900003004");

        mockMvc.perform(patch("/api/v1/b/settings")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    void rejectsNonIntegerValues() throws Exception {
        Cookie admin = adminLogin("13900003011");
        List<String> invalidBodies = List.of(
                "{\"settings\":{\"maxPlayers\":1.9}}",
                "{\"settings\":{\"maxPlayers\":\"7\"}}",
                "{\"settings\":{\"maxPlayers\":true}}",
                "{\"settings\":{\"maxPlayers\":2147483648}}");

        for (String body : invalidBodies) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }

        assertThat(settingsUpdateAuditCount()).isZero();
    }

    @Test
    void rejectsOutOfRangeValuesWithoutWriting() throws Exception {
        Cookie admin = adminLogin("13900003005");
        List<String> invalidBodies = List.of(
                "{\"settings\":{\"maxPlayers\":0}}",
                "{\"settings\":{\"maxPlayers\":100}}",
                "{\"settings\":{\"maxGuests\":-1}}",
                "{\"settings\":{\"maxGuests\":100}}",
                "{\"settings\":{\"maxWaitlist\":-1}}",
                "{\"settings\":{\"maxWaitlist\":100}}");

        for (String body : invalidBodies) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }

        assertThat(jdbc.queryForObject("""
                SELECT CAST(setting_value AS SIGNED) FROM system_setting
                WHERE team_id = 1 AND setting_key = 'registration.maxPlayers'
                """, Integer.class)).isEqualTo(30);
        assertThat(settingsUpdateAuditCount()).isZero();
    }

    @Test
    void acceptsInclusiveBoundaries() throws Exception {
        Cookie admin = adminLogin("13900003006");

        patchSettings(admin, """
                {"settings":{"maxPlayers":1,"maxGuests":0,"maxWaitlist":0}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(1))
                .andExpect(jsonPath("$.data.settings.maxGuests").value(0))
                .andExpect(jsonPath("$.data.settings.maxWaitlist").value(0));

        patchSettings(admin, """
                {"settings":{"maxPlayers":99,"maxGuests":99,"maxWaitlist":99}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(99))
                .andExpect(jsonPath("$.data.settings.maxGuests").value(99))
                .andExpect(jsonPath("$.data.settings.maxWaitlist").value(99));
    }

    @Test
    void patchesAutoCreateMatchSwitchAndRejectsNonBoolean() throws Exception {
        Cookie admin = adminLogin("13900003012");

        patchSettings(admin, "{\"settings\":{\"autoCreateMatch\":false}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoCreateMatch").value(false))
                .andExpect(jsonPath("$.data.settings.autoGrouping").value(true))
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(30));

        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(setting_value) FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.autoCreateEnabled'
                """, String.class)).isEqualTo("BOOLEAN");

        patchSettings(admin, "{\"settings\":{\"autoCreateMatch\":true}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoCreateMatch").value(true));

        for (String body : List.of(
                "{\"settings\":{\"autoCreateMatch\":1}}",
                "{\"settings\":{\"autoCreateMatch\":\"true\"}}")) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
    }

    @Test
    void patchesAutoGroupingSwitchAndRejectsNonBoolean() throws Exception {
        Cookie admin = adminLogin("13900003021");

        patchSettings(admin, "{\"settings\":{\"autoGrouping\":false}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoGrouping").value(false))
                .andExpect(jsonPath("$.data.settings.autoCreateMatch").value(true))
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(30));

        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(setting_value) FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.autoGroupingEnabled'
                """, String.class)).isEqualTo("BOOLEAN");

        patchSettings(admin, "{\"settings\":{\"autoGrouping\":true}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoGrouping").value(true));

        for (String body : List.of(
                "{\"settings\":{\"autoGrouping\":1}}",
                "{\"settings\":{\"autoGrouping\":\"true\"}}")) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
    }

    @Test
    void patchesAutoCreateMatchTemplateAndMergesSubset() throws Exception {
        Cookie admin = adminLogin("13900003020");

        patchSettings(admin, """
                {"settings":{"autoCreateMatchTitle":" 周末切磋 ","autoCreateMatchType":2,
                "autoCreateMatchIncludeGuests":false,"autoCreateMatchScoreHome":2}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoCreateMatchTitle").value("周末切磋"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchVenue").value("聚龙足球场"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchHomeTeam").value("橙队"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchAwayTeam").value("兰队"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchFormat").value("8人制"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchType").value(2))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchTypeLabel").value("TRAINING"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchIncludeGuests").value(false))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchScoreHome").value(2))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchScoreAway").value(0));

        patchSettings(admin, "{\"settings\":{\"autoCreateMatchScoreAway\":3}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoCreateMatchTitle").value("周末切磋"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchScoreHome").value(2))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchScoreAway").value(3));

        assertThat(jdbc.queryForObject("""
                SELECT value_type FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.autoCreateTemplate'
                """, String.class)).isEqualTo("JSON");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.autoCreateMatchTitle'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.autoCreateTemplate'
                """, String.class)).isEqualTo("周末切磋");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(JSON_EXTRACT(setting_value, '$.autoCreateMatchIncludeGuests'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.autoCreateTemplate'
                """, String.class)).isEqualTo("BOOLEAN");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(JSON_EXTRACT(setting_value, '$.autoCreateMatchType'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.autoCreateTemplate'
                """, String.class)).isEqualTo("INTEGER");

        patchSettings(admin, "{\"settings\":{\"autoCreateMatchTitle\":null}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoCreateMatchTitle").value("周末切磋"));

        for (String body : List.of(
                "{\"settings\":{\"autoCreateMatchTitle\":\"  \"}}",
                "{\"settings\":{\"autoCreateMatchTitle\":\"" + "名".repeat(129) + "\"}}",
                "{\"settings\":{\"autoCreateMatchVenue\":\"\"}}",
                "{\"settings\":{\"autoCreateMatchHomeTeam\":\"" + "队".repeat(65) + "\"}}",
                "{\"settings\":{\"autoCreateMatchAwayTeam\":\"\"}}",
                "{\"settings\":{\"autoCreateMatchFormat\":\"" + "制".repeat(17) + "\"}}",
                "{\"settings\":{\"autoCreateMatchType\":0}}",
                "{\"settings\":{\"autoCreateMatchType\":3}}",
                "{\"settings\":{\"autoCreateMatchScoreHome\":-1}}",
                "{\"settings\":{\"autoCreateMatchScoreAway\":256}}",
                "{\"settings\":{\"autoCreateMatchTitle\":1}}",
                "{\"settings\":{\"autoCreateMatchType\":\"1\"}}",
                "{\"settings\":{\"autoCreateMatchIncludeGuests\":\"true\"}}",
                "{\"settings\":{\"autoCreateMatchScoreHome\":1.5}}")) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
    }

    @Test
    void fallsBackPerFieldWhenStoredAutoCreateTemplateIsInvalid() throws Exception {
        Cookie admin = adminLogin("13900003021");
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.autoCreateTemplate',
                        JSON_OBJECT('autoCreateMatchTitle', '  ', 'autoCreateMatchVenue', '新球场',
                                'autoCreateMatchType', 0, 'autoCreateMatchIncludeGuests', 'bad',
                                'autoCreateMatchScoreHome', 300, 'autoCreateMatchScoreAway', 4), 'JSON')
                """);

        mockMvc.perform(get("/api/v1/b/settings").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.autoCreateMatchTitle").value("橙队VS兰队"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchVenue").value("新球场"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchHomeTeam").value("橙队"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchType").value(1))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchTypeLabel").value("INTERNAL"))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchIncludeGuests").value(true))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchScoreHome").value(0))
                .andExpect(jsonPath("$.data.settings.autoCreateMatchScoreAway").value(4));
    }

    @Test
    void patchesDashboardChartVisibilityAndMergesSubset() throws Exception {
        Cookie admin = adminLogin("13900003013");

        patchSettings(admin, """
                {"settings":{"dashboardCharts":{"positions":false,"ledger":false}}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.dashboardCharts.members").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.positions").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.goals").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.monthlyGoals").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.registrations").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.regions").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.ledger").value(false));

        patchSettings(admin, """
                {"settings":{"dashboardCharts":{"members":false}}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.dashboardCharts.members").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.positions").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.goals").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.ledger").value(false));

        patchSettings(admin,
                "{\"settings\":{\"dashboardCharts\":{\"goals\":false,\"monthlyGoals\":false}}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.dashboardCharts.members").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.positions").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.goals").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.monthlyGoals").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.ledger").value(false));

        assertThat(jdbc.queryForObject("""
                SELECT value_type FROM system_setting
                WHERE team_id = 1 AND setting_key = 'dashboard.chartVisibility'
                """, String.class)).isEqualTo("JSON");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(setting_value) FROM system_setting
                WHERE team_id = 1 AND setting_key = 'dashboard.chartVisibility'
                """, String.class)).isEqualTo("OBJECT");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.positions'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'dashboard.chartVisibility'
                """, String.class)).isEqualTo("false");

        for (String body : List.of(
                "{\"settings\":{\"dashboardCharts\":[]}}",
                "{\"settings\":{\"dashboardCharts\":null}}",
                "{\"settings\":{\"dashboardCharts\":{\"positions\":1}}}",
                "{\"settings\":{\"dashboardCharts\":{\"positions\":null}}}",
                "{\"settings\":{\"dashboardCharts\":{\"members\":1}}}",
                "{\"settings\":{\"dashboardCharts\":{\"members\":\"true\"}}}",
                "{\"settings\":{\"dashboardCharts\":{\"members\":null}}}",
                "{\"settings\":{\"dashboardCharts\":{\"goals\":\"true\"}}}")) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
    }

    @Test
    void readsLegacyDashboardChartsWithoutMembersAsVisible() throws Exception {
        Cookie viewer = loginWithPermissions("13900003022", "SETTINGS_LEGACY", "settings:view:any");
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'dashboard.chartVisibility',
                        JSON_OBJECT('positions', FALSE, 'goals', TRUE, 'monthlyGoals', FALSE,
                                'registrations', FALSE, 'regions', TRUE, 'ledger', FALSE), 'JSON')
                """);

        mockMvc.perform(get("/api/v1/b/settings").cookie(viewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.dashboardCharts.members").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.positions").value(false))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.goals").value(true));
    }

    @Test
    void patchesMatchDeadlineTimesAndRejectsInvalidValues() throws Exception {
        Cookie admin = adminLogin("13900003015");

        patchSettings(admin, """
                {"settings":{"signupDeadlineTime":"19:30","cancelLockTime":"19:31"}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.signupDeadlineTime").value("19:30"))
                .andExpect(jsonPath("$.data.settings.cancelLockTime").value("19:31"));

        patchSettings(admin, "{\"settings\":{\"signupDeadlineTime\":\"18:00\"}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.signupDeadlineTime").value("18:00"))
                .andExpect(jsonPath("$.data.settings.cancelLockTime").value("19:31"));

        assertThat(jdbc.queryForObject("""
                SELECT value_type FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.deadlineTimes'
                """, String.class)).isEqualTo("JSON");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.signupDeadlineTime'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.deadlineTimes'
                """, String.class)).isEqualTo("18:00");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.cancelLockTime'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.deadlineTimes'
                """, String.class)).isEqualTo("19:31");

        for (String body : List.of(
                "{\"settings\":{\"signupDeadlineTime\":\"7:00\"}}",
                "{\"settings\":{\"signupDeadlineTime\":\"24:00\"}}",
                "{\"settings\":{\"cancelLockTime\":\"20:60\"}}",
                "{\"settings\":{\"cancelLockTime\":\"20:00:00\"}}",
                "{\"settings\":{\"signupDeadlineTime\":20}}",
                "{\"settings\":{\"cancelLockTime\":true}}",
                "{\"settings\":{\"signupDeadlineTime\":\"21:00\",\"cancelLockTime\":\"20:00\"}}")) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }

        patchSettings(admin, "{\"settings\":{\"signupDeadlineTime\":null}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.signupDeadlineTime").value("18:00"));
    }

    @Test
    void fallsBackToDefaultDeadlineTimesWhenStoredValueIsInvalid() throws Exception {
        Cookie admin = adminLogin("13900003016");
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.deadlineTimes',
                        JSON_OBJECT('signupDeadlineTime', '21:00', 'cancelLockTime', '19:00'), 'JSON')
                """);
        mockMvc.perform(get("/api/v1/b/settings").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.signupDeadlineTime").value("20:00"))
                .andExpect(jsonPath("$.data.settings.cancelLockTime").value("20:01"));

        jdbc.update("""
                UPDATE system_setting
                SET setting_value = JSON_OBJECT('signupDeadlineTime', 'bad', 'cancelLockTime', '21:00')
                WHERE team_id = 1 AND setting_key = 'match.deadlineTimes'
                """);
        mockMvc.perform(get("/api/v1/b/settings").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.signupDeadlineTime").value("20:00"))
                .andExpect(jsonPath("$.data.settings.cancelLockTime").value("21:00"));
    }

    @Test
    void unrelatedPatchDoesNotRewriteCorruptStoredDeadlineTimes() throws Exception {
        Cookie admin = adminLogin("13900003017");
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.deadlineTimes',
                        JSON_OBJECT('signupDeadlineTime', '21:00', 'cancelLockTime', '19:00'), 'JSON')
                """);

        patchSettings(admin, "{\"settings\":{\"maxGuests\":6}}", UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.signupDeadlineTime").value("20:00"))
                .andExpect(jsonPath("$.data.settings.cancelLockTime").value("20:01"));

        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.signupDeadlineTime'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.deadlineTimes'
                """, String.class)).isEqualTo("21:00");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.cancelLockTime'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'match.deadlineTimes'
                """, String.class)).isEqualTo("19:00");
    }

    @Test
    void patchesHomeMenuVisibilityAndMergesSubset() throws Exception {
        Cookie admin = adminLogin("13900003014");

        patchSettings(admin, """
                {"settings":{"homeMenus":{"activities":false,"posts":false}}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.homeMenus.activities").value(false))
                .andExpect(jsonPath("$.data.settings.homeMenus.ledger").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.posts").value(false))
                .andExpect(jsonPath("$.data.settings.homeMenus.sponsors").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.votes").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.dashboard").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.leaderboards").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.cooperation").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.fixedGroups").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.groupingRules").value(true))
                .andExpect(jsonPath("$.data.settings.miniprogramMinVersion").value(""));

        patchSettings(admin,
                "{\"settings\":{\"homeMenus\":{\"ledger\":false,\"fixedGroups\":false,\"groupingRules\":false}}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.homeMenus.activities").value(false))
                .andExpect(jsonPath("$.data.settings.homeMenus.posts").value(false))
                .andExpect(jsonPath("$.data.settings.homeMenus.ledger").value(false))
                .andExpect(jsonPath("$.data.settings.homeMenus.fixedGroups").value(false))
                .andExpect(jsonPath("$.data.settings.homeMenus.groupingRules").value(false))
                .andExpect(jsonPath("$.data.settings.homeMenus.sponsors").value(true));

        assertThat(jdbc.queryForObject("""
                SELECT value_type FROM system_setting
                WHERE team_id = 1 AND setting_key = 'home.menuVisibility'
                """, String.class)).isEqualTo("JSON");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(setting_value) FROM system_setting
                WHERE team_id = 1 AND setting_key = 'home.menuVisibility'
                """, String.class)).isEqualTo("OBJECT");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.activities'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'home.menuVisibility'
                """, String.class)).isEqualTo("false");

        for (String body : List.of(
                "{\"settings\":{\"homeMenus\":[]}}",
                "{\"settings\":{\"homeMenus\":null}}",
                "{\"settings\":{\"homeMenus\":{\"activities\":1}}}",
                "{\"settings\":{\"homeMenus\":{\"activities\":null}}}",
                "{\"settings\":{\"homeMenus\":{\"sponsors\":\"true\"}}}",
                "{\"settings\":{\"homeMenus\":{\"groupingRules\":\"true\"}}}")) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
    }

    @Test
    void patchesMiniprogramMinVersionAndServesItPublicly() throws Exception {
        Cookie admin = adminLogin("13900003018");

        mockMvc.perform(get("/api/v1/c/app/version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.minVersion").value(""));

        patchSettings(admin, "{\"settings\":{\"miniprogramMinVersion\":\"1.2.0\"}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.miniprogramMinVersion").value("1.2.0"));

        assertThat(jdbc.queryForObject("""
                SELECT value_type FROM system_setting
                WHERE team_id = 1 AND setting_key = 'miniprogram.version'
                """, String.class)).isEqualTo("JSON");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(setting_value, '$.minVersion'))
                FROM system_setting
                WHERE team_id = 1 AND setting_key = 'miniprogram.version'
                """, String.class)).isEqualTo("1.2.0");

        mockMvc.perform(get("/api/v1/c/app/version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.minVersion").value("1.2.0"));

        patchSettings(admin, "{\"settings\":{\"miniprogramMinVersion\":null}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.miniprogramMinVersion").value("1.2.0"));

        patchSettings(admin, "{\"settings\":{\"miniprogramMinVersion\":\"\"}}",
                UUID.randomUUID().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.miniprogramMinVersion").value(""));

        for (String body : List.of(
                "{\"settings\":{\"miniprogramMinVersion\":\"1.2\"}}",
                "{\"settings\":{\"miniprogramMinVersion\":\"v1.2.0\"}}",
                "{\"settings\":{\"miniprogramMinVersion\":\"1.02.0\"}}",
                "{\"settings\":{\"miniprogramMinVersion\":\"1.2.3.4\"}}",
                "{\"settings\":{\"miniprogramMinVersion\":\"1.1000.0\"}}",
                "{\"settings\":{\"miniprogramMinVersion\":1}}",
                "{\"settings\":{\"miniprogramMinVersion\":true}}")) {
            patchSettings(admin, body, UUID.randomUUID().toString())
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(40001));
        }
    }

    @Test
    void fallsBackToEmptyMiniprogramMinVersionWhenStoredValueIsInvalid() throws Exception {
        Cookie admin = adminLogin("13900003019");
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'miniprogram.version', JSON_OBJECT('minVersion', 'bad'), 'JSON')
                """);

        mockMvc.perform(get("/api/v1/b/settings").cookie(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.miniprogramMinVersion").value(""));
        mockMvc.perform(get("/api/v1/c/app/version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.minVersion").value(""));
    }

    @Test
    void servesHomeMenuVisibilityPubliclyWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/v1/c/home/menus"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.homeMenus.activities").value(true))
                .andExpect(jsonPath("$.data.homeMenus.ledger").value(true))
                .andExpect(jsonPath("$.data.homeMenus.posts").value(true))
                .andExpect(jsonPath("$.data.homeMenus.sponsors").value(true))
                .andExpect(jsonPath("$.data.homeMenus.votes").value(true))
                .andExpect(jsonPath("$.data.homeMenus.dashboard").value(true))
                .andExpect(jsonPath("$.data.homeMenus.leaderboards").value(true))
                .andExpect(jsonPath("$.data.homeMenus.cooperation").value(true))
                .andExpect(jsonPath("$.data.homeMenus.fixedGroups").value(true))
                .andExpect(jsonPath("$.data.homeMenus.groupingRules").value(true));

        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'home.menuVisibility',
                        JSON_OBJECT('posts', FALSE, 'votes', FALSE, 'dashboard', 'bad'), 'JSON')
                """);

        mockMvc.perform(get("/api/v1/c/home/menus"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.homeMenus.posts").value(false))
                .andExpect(jsonPath("$.data.homeMenus.votes").value(false))
                .andExpect(jsonPath("$.data.homeMenus.dashboard").value(true))
                .andExpect(jsonPath("$.data.homeMenus.activities").value(true));
    }

    @Test
    void writesOneAuditWithFullSnapshotsAndIsIdempotent() throws Exception {
        Cookie admin = adminLogin("13900003007");
        Long adminId = userIdOf("13900003007");
        String idempotencyKey = UUID.randomUUID().toString();

        patchSettings(admin, "{\"settings\":{\"maxPlayers\":42,\"dashboardCharts\":{\"members\":false}}}", idempotencyKey)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(42))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.members").value(false));
        patchSettings(admin, "{\"settings\":{\"maxPlayers\":42,\"dashboardCharts\":{\"members\":false}}}", idempotencyKey)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(42))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.members").value(false));

        assertThat(settingsUpdateAuditCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT CAST(JSON_EXTRACT(payload_json, '$.actorUserId') AS SIGNED)
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, Long.class)).isEqualTo(adminId);
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.targetType'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, String.class)).isEqualTo("SETTINGS");
        assertThat(jdbc.queryForObject("""
                SELECT CAST(JSON_EXTRACT(payload_json, '$.targetId') AS SIGNED)
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, Long.class)).isEqualTo(1L);
        assertThat(snapshotLength("beforeJson")).isEqualTo(20);
        assertThat(snapshotLength("afterJson")).isEqualTo(20);
        assertThat(jdbc.queryForObject("""
                SELECT JSON_TYPE(JSON_EXTRACT(
                    JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')), '$.dashboardCharts'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, String.class)).isEqualTo("OBJECT");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(
                    JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.beforeJson')), '$.dashboardCharts.members'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, String.class)).isEqualTo("true");
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(
                    JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.afterJson')), '$.dashboardCharts.members'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, String.class)).isEqualTo("false");
        assertThat(snapshotNumber("beforeJson", "maxPlayers")).isEqualTo(30);
        assertThat(snapshotNumber("afterJson", "maxPlayers")).isEqualTo(42);
        assertThat(jdbc.queryForObject("""
                SELECT JSON_EXTRACT(payload_json, '$.afterJson')
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, String.class)).contains("autoCreateMatch", "autoCreateMatchTitle");
    }

    @Test
    void enforcesViewAndManagePermissions() throws Exception {
        Cookie viewer = loginWithPermissions("13900003008", "SETTINGS_VIEWER", "settings:view:any");
        mockMvc.perform(get("/api/v1/b/settings").cookie(viewer))
                .andExpect(status().isOk());
        patchSettings(viewer, "{\"settings\":{\"maxPlayers\":41}}", UUID.randomUUID().toString())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        Cookie other = loginWithPermissions("13900003009", "MATCH_VIEWER", "match:view:any");
        mockMvc.perform(get("/api/v1/b/settings").cookie(other))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));

        mockMvc.perform(get("/api/v1/b/settings"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    void newMatchesUseUpdatedRegistrationDefaults() throws Exception {
        Cookie admin = adminLogin("13900003010");
        patchSettings(admin, """
                {"settings":{"maxPlayers":12,"maxGuests":5,"maxWaitlist":3,
                 "signupDeadlineTime":"19:00","cancelLockTime":"19:30"}}
                """, UUID.randomUUID().toString())
                .andExpect(status().isOk());

        MvcResult created = mockMvc.perform(post("/api/v1/b/matches")
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"配置默认值","type":1,"startAt":"%s","endAt":"%s",
                                 "venue":"聚龙足球场","homeTeamName":"橙队","awayTeamName":"兰队"}
                                """.formatted(local("2026-12-01T20:00:00"), local("2026-12-01T22:00:00"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.capacity").value(12))
                .andExpect(jsonPath("$.data.guestCapacity").value(5))
                .andExpect(jsonPath("$.data.waitlistCapacity").value(3))
                .andReturn();
        String body = created.getResponse().getContentAsString();
        assertThat(ShanghaiTime.parseLenient(com.jayway.jsonpath.JsonPath.read(body, "$.data.signupDeadline")))
                .isEqualTo(local("2026-11-30T19:00:00"));
        assertThat(ShanghaiTime.parseLenient(com.jayway.jsonpath.JsonPath.read(body, "$.data.cancelLock")))
                .isEqualTo(local("2026-11-30T19:30:00"));
    }

    private void expectDefaults(org.springframework.test.web.servlet.RequestBuilder request)
            throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.settings.maxPlayers").value(30))
                .andExpect(jsonPath("$.data.settings.maxGuests").value(4))
                .andExpect(jsonPath("$.data.settings.maxWaitlist").value(2))
                .andExpect(jsonPath("$.data.settings.autoCreateMatch").value(true))
                .andExpect(jsonPath("$.data.settings.autoGrouping").value(true))
                .andExpect(jsonPath("$.data.settings.signupDeadlineTime").value("20:00"))
                .andExpect(jsonPath("$.data.settings.cancelLockTime").value("20:01"))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.members").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.positions").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.goals").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.registrations").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.regions").value(true))
                .andExpect(jsonPath("$.data.settings.dashboardCharts.ledger").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.activities").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.ledger").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.posts").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.sponsors").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.votes").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.dashboard").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.leaderboards").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.cooperation").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.fixedGroups").value(true))
                .andExpect(jsonPath("$.data.settings.homeMenus.groupingRules").value(true))
                .andExpect(jsonPath("$.data.settings.miniprogramMinVersion").value(""));
    }

    private ResultActions patchSettings(Cookie actor, String body, String idempotencyKey) throws Exception {
        return mockMvc.perform(patch("/api/v1/b/settings")
                .cookie(actor)
                .with(csrf())
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private int settingsUpdateAuditCount() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """, Integer.class);
    }

    private int snapshotLength(String jsonField) {
        return jdbc.queryForObject("""
                SELECT JSON_LENGTH(JSON_EXTRACT(
                    JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.%s')), '$'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """.formatted(jsonField), Integer.class);
    }

    private int snapshotNumber(String jsonField, String key) {
        return jdbc.queryForObject("""
                SELECT CAST(JSON_EXTRACT(
                    JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.%s')), '$.%s') AS SIGNED)
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'SETTINGS_UPDATE'
                """.formatted(jsonField, key), Integer.class);
    }

    private Cookie adminLogin(String phone) throws Exception {
        insertUser(phone, "ADMIN");
        return login(phone);
    }

    private Cookie loginWithPermissions(String phone, String roleCode, String... permissions)
            throws Exception {
        jdbc.update("INSERT INTO app_role (team_id, code, name, is_default) VALUES (1, ?, ?, 0)",
                roleCode, roleCode);
        Long roleId = jdbc.queryForObject(
                "SELECT id FROM app_role WHERE team_id = 1 AND code = ?", Long.class, roleCode);
        for (String permission : permissions) {
            jdbc.update("""
                    INSERT INTO role_permission (role_id, permission_id)
                    SELECT ?, id FROM permission WHERE code = ?
                    """, roleId, permission);
        }
        insertUser(phone, roleCode);
        return login(phone);
    }

    private void insertUser(String phone, String roleCode) {
        jdbc.update("INSERT INTO app_user (phone, status) VALUES (?, 1)", phone);
        Long userId = userIdOf(phone);
        Long roleId = jdbc.queryForObject(
                "SELECT id FROM app_role WHERE team_id = 1 AND code = ?", Long.class, roleCode);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
    }

    private Long userIdOf(String phone) {
        return jdbc.queryForObject("SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
    }

    private Cookie login(String phone) throws Exception {
        jdbc.update("UPDATE app_user SET password_hash = ? WHERE phone = ?",
                passwordEncoder.encode("Admin123!"), phone);
        MvcResult result = mockMvc.perform(post("/api/v1/b/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phone":"%s","password":"%s"}
                                """.formatted(phone, "Admin123!")))
                .andExpect(status().isOk())
                .andReturn();
        return cookie(result, "YHFC_B");
    }

    private LocalDateTime local(String localDateTime) {
        return ShanghaiTime.parseLenient(localDateTime);
    }
}
