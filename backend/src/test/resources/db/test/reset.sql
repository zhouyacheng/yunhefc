-- 每个集成测试方法前执行：清空可变业务数据，随后由 Flyway V3 重建角色/授权/系统配置，执行 V10 伪删除分组权重，再由 V17 重建活动/账本权限与内置分类，V21 重建内容权限，V23 重建投票权限，V26 重建赞助权限，V29 重建固定小组权限，V30 补授正式球员事件修改/删除权限，V32 补授外挂球员查看权限，V34 补授管理员定时任务权限，V38 重建公共消息权限，V41 重建历史排行榜导入数据权限，V42 清空已注销账号 mp_openid（app_user 已清空，空操作），V47 补授正式球员阵容编辑权限。
-- 不复制种子数据，避免与迁移脚本漂移。
SET NAMES utf8mb4;

TRUNCATE TABLE app_user;
TRUNCATE TABLE player;
TRUNCATE TABLE user_role;
TRUNCATE TABLE role_permission;
TRUNCATE TABLE app_role;
TRUNCATE TABLE system_setting;
TRUNCATE TABLE invite_link;
TRUNCATE TABLE invite_use;
TRUNCATE TABLE team_match;
TRUNCATE TABLE registration;
TRUNCATE TABLE attendance;
TRUNCATE TABLE match_event;
TRUNCATE TABLE event_history;
TRUNCATE TABLE lineup;
TRUNCATE TABLE lineup_slot;
TRUNCATE TABLE match_grouping;
TRUNCATE TABLE match_grouping_player;
TRUNCATE TABLE activity_signup;
TRUNCATE TABLE activity_image;
TRUNCATE TABLE team_activity;
TRUNCATE TABLE team_ledger_entry;
TRUNCATE TABLE ledger_category;
TRUNCATE TABLE content_post_like;
TRUNCATE TABLE content_album_photo;
TRUNCATE TABLE content_post;
TRUNCATE TABLE content_album;
TRUNCATE TABLE vote_selection;
TRUNCATE TABLE vote_option;
TRUNCATE TABLE vote;
TRUNCATE TABLE sponsor;
TRUNCATE TABLE message;
TRUNCATE TABLE match_grouping_fixed_group;
TRUNCATE TABLE fixed_group_swap;
TRUNCATE TABLE fixed_group_member;
TRUNCATE TABLE fixed_group;
TRUNCATE TABLE fixed_group_cycle;
TRUNCATE TABLE player_stats_summary;
TRUNCATE TABLE player_stats_import;
TRUNCATE TABLE cooperation_stats;
TRUNCATE TABLE notification;
TRUNCATE TABLE audit_log;
TRUNCATE TABLE outbox_event;
TRUNCATE TABLE consumed_event;
TRUNCATE TABLE idempotency_key;

-- 保留 Flyway 预置阵型，删除测试创建的自定义阵型。
DELETE fs FROM formation_slot fs
JOIN formation_template ft ON ft.id = fs.template_id
WHERE ft.is_preset = 0;
DELETE FROM formation_template WHERE is_preset = 0;
