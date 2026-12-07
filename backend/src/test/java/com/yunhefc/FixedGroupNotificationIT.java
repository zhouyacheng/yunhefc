package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.FixedGroupPublishedEvent;
import com.yunhefc.infra.outbox.OutboxEventDispatcher;
import com.yunhefc.infra.outbox.OutboxMessage;
import com.yunhefc.notification.application.NotificationEventHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;
import java.util.UUID;

/**
 * 固定小组公示 → 站内通知接线（P-191）：17 广播全体持 fixedgroup:view:any 的正常账号（正式球员与管理员），
 * ref_type=FIXED_GROUP，重复投递经 consumed_event 去重；GUEST（无权限码）不收。
 */
class FixedGroupNotificationIT extends IntegrationTestSupport {

    @Autowired
    private NotificationEventHandler notificationEventHandler;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void publishBroadcastsType17AndDeduplicates() throws Exception {
        Long player = seedUser("13988000011", "PLAYER");
        Long admin = seedUser("13988000012", "ADMIN");
        Long guest = seedUser("13988000013", "GUEST");

        String eventId = UUID.randomUUID().toString();
        applyPublish(eventId,
                objectMapper.writeValueAsString(new FixedGroupPublishedEvent(601L, "2027Q1")), 9301L);

        Map<String, Object> created = latestNotification(player);
        assertThat(created.get("type")).isEqualTo(17);
        assertThat(created.get("title")).isEqualTo("固定小组已公示");
        assertThat((String) created.get("body")).contains("2027Q1").contains("已公示");
        assertThat(created.get("ref_type")).isEqualTo("FIXED_GROUP");
        assertThat(((Number) created.get("ref_id")).longValue()).isEqualTo(601L);
        assertThat(notificationCount(admin, 17)).isEqualTo(1);
        assertThat(notificationCount(guest, 17)).isZero();

        // 同 eventId 重放：consumed_event 去重，不再新增通知。
        applyPublish(eventId,
                objectMapper.writeValueAsString(new FixedGroupPublishedEvent(601L, "2027Q1")), 9302L);
        assertThat(notificationCount(player, 17)).isEqualTo(1);
        assertThat(notificationCount(admin, 17)).isEqualTo(1);
    }

    @Test
    void disabledUserDoesNotReceive() throws Exception {
        Long player = seedUser("13988000021", "PLAYER");
        jdbc.update("UPDATE app_user SET status = 2 WHERE id = ?", player);

        applyPublish(UUID.randomUUID().toString(),
                objectMapper.writeValueAsString(new FixedGroupPublishedEvent(602L, "2027Q2")), 9311L);

        assertThat(notificationCount(player, 17)).isZero();
    }

    private void applyPublish(String eventId, String payloadJson, long offset) throws Exception {
        OutboxMessage message = new OutboxMessage(
                eventId, 1L, "FIXED_GROUP", 601L, EventTypes.FIXED_GROUP_PUBLISHED, payloadJson);
        notificationEventHandler.apply(
                objectMapper.writeValueAsString(message),
                OutboxEventDispatcher.NOTIFICATION_CHANNEL, 0, offset);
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

    private Map<String, Object> latestNotification(Long userId) {
        return jdbc.queryForMap("""
                SELECT type, title, body, ref_type, ref_id
                FROM notification WHERE user_id = ? ORDER BY id DESC LIMIT 1
                """, userId);
    }

    private int notificationCount(Long userId, int type) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE user_id = ? AND type = ?",
                Integer.class, userId, type);
    }
}
