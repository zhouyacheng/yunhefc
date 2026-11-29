package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yunhefc.common.time.ShanghaiTime;
import com.yunhefc.contracts.messaging.EventTypes;
import com.yunhefc.contracts.messaging.VoteCancelledEvent;
import com.yunhefc.contracts.messaging.VoteCreatedEvent;
import com.yunhefc.infra.outbox.OutboxEventDispatcher;
import com.yunhefc.infra.outbox.OutboxMessage;
import com.yunhefc.notification.application.NotificationEventHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * 投票事件 → 站内通知接线（P-175）：15/16 广播全体持 vote:view:any 的正常账号，
 * ref_type=VOTE，重复投递经 consumed_event 去重；GUEST（无权限码）不收。
 */
class VoteNotificationIT extends IntegrationTestSupport {

    @Autowired
    private NotificationEventHandler notificationEventHandler;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void voteCreatedBroadcastsType15AndDeduplicates() throws Exception {
        Long player = seedUser("13977000011", "PLAYER");
        Long admin = seedUser("13977000012", "ADMIN");
        Long guest = seedUser("13977000013", "GUEST");
        LocalDateTime deadline = ShanghaiTime.now().plusDays(3);

        String eventId = UUID.randomUUID().toString();
        applyVote(eventId, EventTypes.VOTE_CREATED,
                objectMapper.writeValueAsString(new VoteCreatedEvent(501L, "球衣配色选型", deadline)), 9001L);

        Map<String, Object> created = latestNotification(player);
        assertThat(created.get("type")).isEqualTo(15);
        assertThat(created.get("title")).isEqualTo("新投票");
        assertThat((String) created.get("body")).contains("球衣配色选型").contains("已发起投票");
        assertThat(created.get("ref_type")).isEqualTo("VOTE");
        assertThat(((Number) created.get("ref_id")).longValue()).isEqualTo(501L);
        assertThat(notificationCount(admin, 15)).isEqualTo(1);
        assertThat(notificationCount(guest, 15)).isZero();

        // 同 eventId 重放：consumed_event 去重，不再新增通知。
        applyVote(eventId, EventTypes.VOTE_CREATED,
                objectMapper.writeValueAsString(new VoteCreatedEvent(501L, "球衣配色选型", deadline)), 9002L);
        assertThat(notificationCount(player, 15)).isEqualTo(1);
        assertThat(notificationCount(admin, 15)).isEqualTo(1);
    }

    @Test
    void voteCancelledBroadcastsType16() throws Exception {
        Long player = seedUser("13977000021", "PLAYER");

        applyVote(UUID.randomUUID().toString(), EventTypes.VOTE_CANCELLED,
                objectMapper.writeValueAsString(new VoteCancelledEvent(502L, "训练歌单征集")), 9101L);

        Map<String, Object> cancelled = latestNotification(player);
        assertThat(cancelled.get("type")).isEqualTo(16);
        assertThat(cancelled.get("title")).isEqualTo("投票取消");
        assertThat((String) cancelled.get("body")).contains("训练歌单征集").contains("已取消");
        assertThat(cancelled.get("ref_type")).isEqualTo("VOTE");
        assertThat(((Number) cancelled.get("ref_id")).longValue()).isEqualTo(502L);
    }

    @Test
    void disabledUserDoesNotReceive() throws Exception {
        Long player = seedUser("13977000031", "PLAYER");
        jdbc.update("UPDATE app_user SET status = 2 WHERE id = ?", player);

        applyVote(UUID.randomUUID().toString(), EventTypes.VOTE_CREATED,
                objectMapper.writeValueAsString(new VoteCreatedEvent(
                        503L, "注销用户不收", ShanghaiTime.now().plusDays(1))), 9201L);

        assertThat(notificationCount(player, 15)).isZero();
    }

    private void applyVote(String eventId, String eventType, String payloadJson, long offset)
            throws Exception {
        OutboxMessage message = new OutboxMessage(
                eventId, 1L, "VOTE", 501L, eventType, payloadJson);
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
