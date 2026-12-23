package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.match.application.MatchAutoCreationApplicationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;

class MatchAutoCreateIT extends IntegrationTestSupport {

    @Autowired
    private MatchAutoCreationApplicationService autoCreationService;

    @Test
    void createsSaturdayInternalMatchWithDefaultSettings() {
        LocalDate saturday = futureSaturday();

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isTrue();

        LocalDateTime startAt = saturday.atTime(16, 0);
        LocalDateTime endAt = saturday.atTime(18, 0);
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT title, type, format, venue, season, home_team_name, away_team_name,
                       our_side, status, manual_status, capacity, guest_capacity, waitlist_capacity,
                       include_guests, score_home, score_away, created_by,
                       DATE_FORMAT(start_at, '%Y-%m-%d %H:%i:%s') AS start_text,
                       DATE_FORMAT(end_at, '%Y-%m-%d %H:%i:%s') AS end_text,
                       DATE_FORMAT(signup_deadline, '%Y-%m-%d %H:%i:%s') AS deadline_text,
                       DATE_FORMAT(cancel_lock, '%Y-%m-%d %H:%i:%s') AS lock_text
                FROM team_match
                WHERE team_id = 1 AND start_at = ?
                """, startAt);

        assertThat(row.get("title")).isEqualTo("橙队VS兰队");
        assertThat(((Number) row.get("type")).intValue()).isEqualTo(1);
        assertThat(row.get("format")).isEqualTo("8人制");
        assertThat(row.get("venue")).isEqualTo("聚龙足球场");
        assertThat(row.get("season")).isEqualTo(String.valueOf(saturday.getYear()));
        assertThat(row.get("home_team_name")).isEqualTo("橙队");
        assertThat(row.get("away_team_name")).isEqualTo("兰队");
        assertThat(row.get("our_side")).isNull();
        assertThat(((Number) row.get("status")).intValue()).isZero();
        assertThat(row.get("manual_status")).isEqualTo(false);
        assertThat(((Number) row.get("capacity")).intValue()).isEqualTo(30);
        assertThat(((Number) row.get("guest_capacity")).intValue()).isEqualTo(4);
        assertThat(((Number) row.get("waitlist_capacity")).intValue()).isEqualTo(2);
        assertThat(row.get("include_guests")).isEqualTo(true);
        assertThat(((Number) row.get("score_home")).intValue()).isZero();
        assertThat(((Number) row.get("score_away")).intValue()).isZero();
        assertThat(((Number) row.get("created_by")).longValue()).isZero();
        assertThat(row.get("start_text")).isEqualTo(text(startAt));
        assertThat(row.get("end_text")).isEqualTo(text(endAt));
        assertThat(row.get("deadline_text")).isEqualTo(text(saturday.minusDays(1).atTime(20, 0)));
        assertThat(row.get("lock_text")).isEqualTo(text(saturday.minusDays(1).atTime(20, 1)));
        assertThat(jdbc.queryForObject("""
                SELECT JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.actorName'))
                FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED'
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'MATCH_CREATE'
                """, String.class)).isEqualTo("系统");
    }

    @Test
    void usesCurrentSystemSettingDefaultsForQuotas() {
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'registration.maxPlayers', CAST('12' AS JSON), 'NUMBER'),
                       (1, 'registration.maxGuests', CAST('5' AS JSON), 'NUMBER'),
                       (1, 'registration.maxWaitlist', CAST('3' AS JSON), 'NUMBER')
                ON DUPLICATE KEY UPDATE
                    setting_value = VALUES(setting_value),
                    value_type = VALUES(value_type),
                    is_deleted = 0
                """);
        LocalDate saturday = futureSaturday();

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isTrue();

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT capacity, guest_capacity, waitlist_capacity
                FROM team_match
                WHERE team_id = 1 AND start_at = ? AND is_deleted = 0
                """, saturday.atTime(16, 0));
        assertThat(((Number) row.get("capacity")).intValue()).isEqualTo(12);
        assertThat(((Number) row.get("guest_capacity")).intValue()).isEqualTo(5);
        assertThat(((Number) row.get("waitlist_capacity")).intValue()).isEqualTo(3);
    }

    @Test
    void usesCurrentSystemSettingTemplate() {
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.autoCreateTemplate',
                        JSON_OBJECT('autoCreateMatchTitle', '周六训练赛',
                                'autoCreateMatchVenue', '新球场',
                                'autoCreateMatchHomeTeam', '红队',
                                'autoCreateMatchAwayTeam', '蓝队',
                                'autoCreateMatchFormat', '11人制',
                                'autoCreateMatchType', 2,
                                'autoCreateMatchIncludeGuests', FALSE,
                                'autoCreateMatchScoreHome', 2,
                                'autoCreateMatchScoreAway', 3), 'JSON')
                """);
        LocalDate saturday = futureSaturday();

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isTrue();

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT title, type, format, venue, home_team_name, away_team_name,
                       include_guests, score_home, score_away
                FROM team_match
                WHERE team_id = 1 AND start_at = ? AND is_deleted = 0
                """, saturday.atTime(16, 0));
        assertThat(row.get("title")).isEqualTo("周六训练赛");
        assertThat(((Number) row.get("type")).intValue()).isEqualTo(2);
        assertThat(row.get("format")).isEqualTo("11人制");
        assertThat(row.get("venue")).isEqualTo("新球场");
        assertThat(row.get("home_team_name")).isEqualTo("红队");
        assertThat(row.get("away_team_name")).isEqualTo("蓝队");
        assertThat(row.get("include_guests")).isEqualTo(false);
        assertThat(((Number) row.get("score_home")).intValue()).isEqualTo(2);
        assertThat(((Number) row.get("score_away")).intValue()).isEqualTo(3);
    }

    @Test
    void usesCurrentSystemSettingDeadlineTimes() {
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.deadlineTimes',
                        JSON_OBJECT('signupDeadlineTime', '19:15', 'cancelLockTime', '19:45'), 'JSON')
                ON DUPLICATE KEY UPDATE
                    setting_value = VALUES(setting_value),
                    value_type = VALUES(value_type),
                    is_deleted = 0
                """);
        LocalDate saturday = futureSaturday();

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isTrue();

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT DATE_FORMAT(signup_deadline, '%Y-%m-%d %H:%i:%s') AS deadline_text,
                       DATE_FORMAT(cancel_lock, '%Y-%m-%d %H:%i:%s') AS lock_text
                FROM team_match
                WHERE team_id = 1 AND start_at = ? AND is_deleted = 0
                """, saturday.atTime(16, 0));
        assertThat(row.get("deadline_text")).isEqualTo(text(saturday.minusDays(1).atTime(19, 15)));
        assertThat(row.get("lock_text")).isEqualTo(text(saturday.minusDays(1).atTime(19, 45)));
    }

    @Test
    void skipsWhenSwitchIsOff() {
        jdbc.update("""
                INSERT INTO system_setting (team_id, setting_key, setting_value, value_type)
                VALUES (1, 'match.autoCreateEnabled', CAST('false' AS JSON), 'BOOLEAN')
                """);
        LocalDate saturday = futureSaturday();

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isFalse();
        assertThat(matchCount(saturday)).isZero();
    }

    @Test
    void skipsWhenMatchAlreadyExistsAtStartTime() {
        LocalDate saturday = futureSaturday();

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isTrue();
        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isFalse();
        assertThat(matchCount(saturday)).isEqualTo(1);
    }

    @Test
    void createsAgainWhenOnlyDeletedMatchExistsAtStartTime() {
        LocalDate saturday = futureSaturday();

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isTrue();
        jdbc.update("UPDATE team_match SET is_deleted = 1 WHERE team_id = 1 AND start_at = ?",
                saturday.atTime(16, 0));

        assertThat(autoCreationService.createForWeek(mondayOf(saturday))).isTrue();
        assertThat(matchCount(saturday)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM team_match WHERE team_id = 1 AND start_at = ?
                """, Integer.class, saturday.atTime(16, 0))).isEqualTo(2);
    }

    @Test
    void skipsLateCatchUpThatWouldOtherwiseTargetNextSaturday() {
        LocalDate lastSaturday = LocalDate.now(ShanghaiTime.ZONE).minusWeeks(2)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY));

        assertThat(autoCreationService.createForWeek(lastSaturday.plusDays(1))).isFalse();
        assertThat(matchCount(lastSaturday)).isZero();
    }

    @Test
    void skipsWhenScheduledWeekHasPassed() {
        LocalDate lastSaturday = LocalDate.now(ShanghaiTime.ZONE).minusWeeks(2)
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));

        assertThat(autoCreationService.createForWeek(mondayOf(lastSaturday))).isFalse();
        assertThat(matchCount(lastSaturday)).isZero();
    }

    private int matchCount(LocalDate saturday) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM team_match
                WHERE team_id = 1 AND start_at = ? AND is_deleted = 0
                """, Integer.class, saturday.atTime(16, 0));
    }

    private LocalDate futureSaturday() {
        return LocalDate.now(ShanghaiTime.ZONE).plusWeeks(2)
                .with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
    }

    private LocalDate mondayOf(LocalDate saturday) {
        return saturday.minusDays(5);
    }

    private String text(LocalDateTime value) {
        return value.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
}
