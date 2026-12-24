package com.yunhefc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yunhefc.common.time.ShanghaiTime;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * ACT-14 活动删除：任意状态伪删除、级联清理、账本/相册解绑、审计、无通知、版本冲突。
 */
class ActivityDeleteIT extends ActivityITSupport {

    @Test
    void deleteCascadesSignupsImagesAndDetachesReferences() throws Exception {
        Cookie admin = bAdminLogin("13900009101");
        Long playerId = createPlayerUser("13900009102", "活动删除测试", 77, 1);
        Long activityId = activityId(createActivity(admin, "待删除活动", futureAt(30, 18), 4));

        jdbc.update("""
                INSERT INTO activity_signup (activity_id, player_id, with_family, status)
                VALUES (?, ?, 0, 0)
                """, activityId, playerId);
        jdbc.update("""
                INSERT INTO activity_image (activity_id, image_key, sort_no)
                VALUES (?, 'activity/12/01JABCDEFGHJKMNPQRSTVWXYZ0.png', 0)
                """, activityId);
        Long categoryId = jdbc.queryForObject(
                "SELECT id FROM ledger_category WHERE team_id = 1 AND is_deleted = 0 LIMIT 1",
                Long.class);
        Long ledgerId = insertLedger(categoryId, activityId);
        jdbc.update("""
                INSERT INTO content_album (team_id, title, activity_id, created_by)
                VALUES (1, '活动相册', ?, ?)
                """, activityId, userId("13900009101"));
        jdbc.update("""
                INSERT INTO invite_link (team_id, type, token_hash, activity_id, inviter_user_id,
                                         expires_at, max_uses, used_count, status)
                VALUES (1, 2, SHA2('DEL-ACTIVITY-INVITE', 256), ?, ?,
                        DATE_ADD(NOW(3), INTERVAL 1 DAY), NULL, 0, 0)
                """, activityId, userId("13900009101"));

        mockMvc.perform(delete("/api/v1/b/activities/" + activityId)
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":0}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deleted").value(true));

        assertThat(count("SELECT COUNT(*) FROM team_activity WHERE id = ? AND is_deleted = 1", activityId))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM activity_signup WHERE activity_id = ? AND is_deleted = 1",
                activityId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM activity_image WHERE activity_id = ? AND is_deleted = 1",
                activityId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM team_ledger_entry WHERE id = ? AND activity_id IS NULL",
                ledgerId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM content_album WHERE activity_id = ?", activityId)).isZero();
        assertThat(count("SELECT COUNT(*) FROM invite_link WHERE activity_id = ? AND status = 1",
                activityId)).isEqualTo(1);

        // 活动软删除后，INV-01 失效票根仍保留活动展示信息（P-250）。
        mockMvc.perform(get("/api/v1/c/invites/DEL-ACTIVITY-INVITE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.type").value(2))
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.activity.title").value("待删除活动"))
                .andExpect(jsonPath("$.data.activity.location").value("队内餐厅"));
        // B11 列表对已删除活动显示「—」，不返回活动摘要。
        mockMvc.perform(get("/api/v1/b/invites").cookie(admin).param("type", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].activityId").value(activityId))
                .andExpect(jsonPath("$.data.items[0].activity").value((Object) null));
        assertThat(count("""
                SELECT COUNT(*) FROM outbox_event
                WHERE event_type = 'AUDIT_RECORDED' AND aggregate_id = ?
                  AND JSON_UNQUOTE(JSON_EXTRACT(payload_json, '$.action')) = 'ACTIVITY_DELETE'
                """, activityId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM outbox_event WHERE event_type = 'ACTIVITY_CANCELLED' AND aggregate_id = ?",
                activityId)).isZero();

        mockMvc.perform(get("/api/v1/b/activities/" + activityId).cookie(admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteRejectsStaleVersion() throws Exception {
        Cookie admin = bAdminLogin("13900009103");
        Long activityId = activityId(createActivity(admin, "版本冲突活动", futureAt(30, 18), 4));

        mockMvc.perform(delete("/api/v1/b/activities/" + activityId)
                        .cookie(admin)
                        .with(csrf())
                        .header("Idempotency-Key", idemKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version":99}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));

        assertThat(count("SELECT COUNT(*) FROM team_activity WHERE id = ? AND is_deleted = 0", activityId))
                .isEqualTo(1);
    }

    private Long insertLedger(Long categoryId, Long activityId) {
        jdbc.update("""
                INSERT INTO team_ledger_entry (team_id, type, category_id, amount, description,
                                               occurred_at, activity_id, created_by)
                VALUES (1, 1, ?, 100.00, '活动支出', ?, ?, ?)
                """, categoryId, ShanghaiTime.now(), activityId, userId("13900009101"));
        return jdbc.queryForObject(
                "SELECT id FROM team_ledger_entry WHERE activity_id = ?", Long.class, activityId);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
