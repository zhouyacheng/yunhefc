package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.infra.outbox.OutboxEvent;
import com.yunhefc.infra.outbox.OutboxEventDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 通知路由端到端：每种通知事件经 OutboxEventDispatcher → NotificationEventHandler →
 * NotificationAdapterRegistry 落到各自 adapter。载荷按生产端形状构造，报名成功使用
 * 缺赛季字段的旧载荷，钉住存量消息可被新处理器消费。
 */
class NotificationRoutingIT extends IntegrationTestSupport {

    @Autowired
    private OutboxEventDispatcher dispatcher;

    @Test
    void dispatchesEveryNotificationEventTypeThroughItsAdapter() throws Exception {
        Long player = seedUser("13978000001", "PLAYER");
        Long admin = seedUser("13978000002", "ADMIN");
        Long playerId = seedPlayer(player, "路由通知球员");
        seedRegistration(902L, playerId);
        seedRegistration(903L, playerId);
        seedActivitySignup(905L, playerId);

        List<Event> events = List.of(
                new Event(EventTypes.ACCOUNT_APPROVED, "USER",
                        "{\"userId\":%d,\"actorUserId\":1}".formatted(player)),
                new Event(EventTypes.ACCOUNT_DISABLED, "USER",
                        "{\"userId\":%d,\"actorUserId\":1}".formatted(player)),
                new Event(EventTypes.ROLE_CHANGED, "USER",
                        "{\"userId\":%d,\"roles\":[\"PLAYER\"],\"actorUserId\":1}".formatted(player)),
                new Event(EventTypes.REGISTRATION_CONFIRMED, "MATCH",
                        "{\"userId\":%d,\"matchId\":900,\"matchTitle\":\"旧载荷比赛\"}".formatted(player)),
                new Event(EventTypes.WAITLIST_PROMOTED, "MATCH",
                        ("{\"userId\":%d,\"matchId\":901,\"matchTitle\":\"递补比赛\","
                                + "\"season\":\"2099\",\"seasonMatchNo\":1,\"totalMatchNo\":2}")
                                .formatted(player)),
                new Event(EventTypes.MATCH_POSTPONED, "MATCH",
                        "{\"matchId\":902,\"matchTitle\":\"延期比赛\","
                                + "\"startAt\":\"2026-12-20T19:00:00+08:00\",\"rescheduled\":false}"),
                new Event(EventTypes.MATCH_CANCELLED, "MATCH",
                        "{\"matchId\":903,\"matchTitle\":\"取消比赛\",\"reason\":\"场地临时封闭\"}"),
                new Event(EventTypes.ACTIVITY_CREATED, "ACTIVITY",
                        "{\"activityId\":904,\"activityTitle\":\"新活动\","
                                + "\"startAt\":\"2026-12-03T18:00:00+08:00\",\"location\":\"球场\"}"),
                new Event(EventTypes.ACTIVITY_CANCELLED, "ACTIVITY",
                        "{\"activityId\":905,\"activityTitle\":\"取消活动\",\"reason\":\"餐厅停业\"}"),
                new Event(EventTypes.CONTENT_REPORTED, "CONTENT_POST",
                        "{\"targetType\":0,\"targetId\":55,\"refId\":55,\"reason\":\"含攻击性内容\"}"),
                new Event(EventTypes.VOTE_CREATED, "VOTE",
                        "{\"voteId\":906,\"voteTitle\":\"球衣配色\","
                                + "\"deadlineAt\":\"2026-12-01T18:00:00\"}"),
                new Event(EventTypes.VOTE_CANCELLED, "VOTE",
                        "{\"voteId\":906,\"voteTitle\":\"球衣配色\"}"),
                new Event(EventTypes.FIXED_GROUP_PUBLISHED, "FIXED_GROUP",
                        "{\"cycleId\":907,\"quarter\":\"2027Q1\"}"));

        assertThat(events.stream().map(Event::eventType).collect(Collectors.toSet()))
                .as("每种通知事件都必须在此端到端覆盖")
                .isEqualTo(EventTypes.NOTIFICATION_EVENTS);

        long outboxId = 1;
        for (Event event : events) {
            dispatcher.dispatch(event.toOutbox(outboxId++)).get();
        }

        assertThat(count("""
                SELECT COUNT(*) FROM consumed_event
                WHERE consumer_group = 'yunhefc-notification'""")).isEqualTo(events.size());
        assertThat(consumedOffsetRows()).isEqualTo(events.size());

        for (int type : new int[]{0, 1, 9, 10, 11}) {
            assertThat(notificationCount(player, type)).as("本人通知 type=%d", type).isEqualTo(1);
        }
        // 赛程变更/取消与活动取消只通知有效报名者。
        assertNotification(player, 7, "MATCH", 902L, "比赛延期", "延期比赛", "12月20日 19:00");
        assertNotification(player, 8, "MATCH", 903L, "比赛取消", "取消比赛", "场地临时封闭");
        assertNotification(player, 13, "ACTIVITY", 905L, "活动取消", "取消活动", "餐厅停业");
        // 活动创建广播全部正常账号。
        assertNotification(player, 12, "ACTIVITY", 904L, "新活动", "球场");
        assertNotification(admin, 12, "ACTIVITY", 904L, "新活动", "球场");
        // 举报只给持 content:delete:any 的管理员。
        assertNotification(admin, 14, "CONTENT_POST", 55L, "内容举报", "动态", "含攻击性内容");
        assertThat(notificationCount(player, 14)).isZero();
        // 投票广播全体持 vote:view:any 的正常账号（正式球员与管理员）。
        for (Long userId : new Long[]{player, admin}) {
            assertNotification(userId, 15, "VOTE", 906L, "新投票", "球衣配色");
            assertNotification(userId, 16, "VOTE", 906L, "投票取消", "球衣配色");
        }
        // 固定小组公示广播正式球员与管理员。
        for (Long userId : new Long[]{player, admin}) {
            assertNotification(userId, 17, "FIXED_GROUP", 907L, "固定小组已公示", "2027Q1");
        }

        // 旧载荷缺赛季字段时仍生成原文案，且落点类型不变。
        Map<String, Object> legacy = jdbc.queryForMap("""
                SELECT body, ref_type, ref_id FROM notification
                WHERE user_id = ? AND type = 0
                """, player);
        assertThat(legacy.get("body")).isEqualTo("你已成功报名「旧载荷比赛」，请留意赛前通知。");
        assertThat(legacy.get("ref_type")).isEqualTo("MATCH");
        assertThat(((Number) legacy.get("ref_id")).longValue()).isEqualTo(900L);
    }

    private void assertNotification(Long userId, int type, String refType, long refId,
                                    String title, String... bodyParts) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT title, body, ref_type, ref_id FROM notification
                WHERE user_id = ? AND type = ?
                """, userId, type);
        assertThat(row.get("title")).as("type=%d 标题", type).isEqualTo(title);
        assertThat(row.get("ref_type")).as("type=%d 落点类型", type).isEqualTo(refType);
        assertThat(((Number) row.get("ref_id")).longValue()).as("type=%d 落点 ID", type)
                .isEqualTo(refId);
        for (String bodyPart : bodyParts) {
            assertThat((String) row.get("body")).as("type=%d 正文", type).contains(bodyPart);
        }
    }

    private Long seedPlayer(Long userId, String name) {
        jdbc.update("""
                INSERT INTO player (team_id, user_id, name, type, position, skill)
                VALUES (1, ?, ?, 1, 1, 3)
                """, userId, name);
        return jdbc.queryForObject(
                "SELECT id FROM player WHERE user_id = ?", Long.class, userId);
    }

    private void seedRegistration(Long matchId, Long playerId) {
        jdbc.update("""
                INSERT INTO registration (match_id, player_id, type, status, registered_at)
                VALUES (?, ?, 1, 0, NOW(3))
                """, matchId, playerId);
    }

    private void seedActivitySignup(Long activityId, Long playerId) {
        jdbc.update("""
                INSERT INTO activity_signup (activity_id, player_id, status)
                VALUES (?, ?, 0)
                """, activityId, playerId);
    }

    private int consumedOffsetRows() {
        return count("""
                SELECT COUNT(*) FROM consumed_event
                WHERE topic = 'outbox.notification' AND partition_no = 0""");
    }

    private Long seedUser(String phone, String roleCode) {
        jdbc.update("INSERT INTO app_user (phone, password_hash, status) VALUES (?, 'x', 1)", phone);
        Long userId = jdbc.queryForObject(
                "SELECT id FROM app_user WHERE phone = ?", Long.class, phone);
        Long roleId = jdbc.queryForObject(
                "SELECT id FROM app_role WHERE team_id = 1 AND code = ?", Long.class, roleCode);
        jdbc.update("INSERT INTO user_role (user_id, role_id) VALUES (?, ?)", userId, roleId);
        return userId;
    }

    private int notificationCount(Long userId, int type) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE user_id = ? AND type = ?",
                Integer.class, userId, type);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    private record Event(String eventType, String aggregateType, String payload) {

        OutboxEvent toOutbox(long id) {
            OutboxEvent event = new OutboxEvent();
            event.setId(id);
            event.setEventId(UUID.randomUUID().toString());
            event.setTeamId(1L);
            event.setAggregateType(aggregateType);
            event.setAggregateId(1L);
            event.setEventType(eventType);
            event.setPayloadJson(payload);
            return event;
        }
    }
}
