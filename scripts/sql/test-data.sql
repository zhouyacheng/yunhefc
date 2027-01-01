-- 云河FC 测试数据（测试球员及关联数据）
-- 适用：MySQL 8.4，先执行 schema.sql；测试库使用，不要在生产执行。
-- 枚举字段使用 04 §2.4 的数字编码；角色 code 仍为字符串 GUEST/PLAYER/ADMIN。
-- 假设：球队为“云河FC”，创建/审核人为测试账号 1001；球员 1001-1015、1030-1035、1040-1059 为正式，1016-1020 为外挂。
-- 说明：仅为 1001（ADMIN）/1002（PLAYER）/1016（GUEST）/1022（ADMIN）/1023（PLAYER）写入测试密码 Passw0rd!，其余账号 password_hash 为空。

SET NAMES utf8mb4;
SET time_zone = '+08:00';
START TRANSACTION;

-- 球队与默认角色（已存在则复用）
INSERT INTO team (id, name, short_name)
VALUES (1, '云河FC', '云河FC')
ON DUPLICATE KEY UPDATE name = VALUES(name), short_name = VALUES(short_name);

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO app_role (team_id, code, name, is_default)
VALUES
  (@team_id, 'GUEST', '外挂球员', 1),
  (@team_id, 'PLAYER', '正式球员', 1),
  (@team_id, 'ADMIN', '管理员', 1)
ON DUPLICATE KEY UPDATE name = VALUES(name), is_default = VALUES(is_default);

SET @guest_role_id = (SELECT id FROM app_role WHERE team_id = @team_id AND code = 'GUEST' LIMIT 1);
SET @player_role_id = (SELECT id FROM app_role WHERE team_id = @team_id AND code = 'PLAYER' LIMIT 1);
SET @admin_role_id = (SELECT id FROM app_role WHERE team_id = @team_id AND code = 'ADMIN' LIMIT 1);

-- 账号：1001-1015 正式，1016-1020 外挂
-- 1001（ADMIN）、1002（PLAYER）、1022（ADMIN）与 1023（PLAYER）写入测试密码 Passw0rd!，供 dev profile + Playwright 冒烟登录；1016 的密码由 B4 区块追加；其余账号保留 NULL。
-- 1022 为 B07/B08/B09/B10 共用管理员，1023 为 B 端只读用例专用球员，分摊 AUTH-15 每手机号 50 次/分钟限流。
INSERT INTO app_user (id, phone, password_hash, mp_openid, status)
VALUES
  (1001, '13910000001', '$2a$10$qmeKj/JGIZ0ySYfKgjile.pL0O8Z64ucVOfOEC83DlI4jP24hVcpC', NULL, 1),
  (1002, '13910000002', '$2a$10$qmeKj/JGIZ0ySYfKgjile.pL0O8Z64ucVOfOEC83DlI4jP24hVcpC', NULL, 1),
  (1003, '13910000003', NULL, NULL, 1),
  (1004, '13910000004', NULL, NULL, 1),
  (1005, '13910000005', NULL, NULL, 1),
  (1006, '13910000006', NULL, NULL, 1),
  (1007, '13910000007', NULL, NULL, 1),
  (1008, '13910000008', NULL, NULL, 1),
  (1009, '13910000009', NULL, NULL, 1),
  (1010, '13910000010', NULL, NULL, 1),
  (1011, '13910000011', NULL, NULL, 1),
  (1012, '13910000012', NULL, NULL, 1),
  (1013, '13910000013', NULL, NULL, 1),
  (1014, '13910000014', NULL, NULL, 1),
  (1015, '13910000015', NULL, NULL, 1),
  (1016, '13910000016', NULL, NULL, 1),
  (1017, '13910000017', NULL, NULL, 1),
  (1018, '13910000018', NULL, NULL, 1),
  (1019, '13910000019', NULL, NULL, 1),
  (1020, '13910000020', NULL, NULL, 1),
  (1022, '13910000022', '$2a$10$qmeKj/JGIZ0ySYfKgjile.pL0O8Z64ucVOfOEC83DlI4jP24hVcpC', NULL, 1),
  (1023, '13910000023', '$2a$10$qmeKj/JGIZ0ySYfKgjile.pL0O8Z64ucVOfOEC83DlI4jP24hVcpC', NULL, 1)
ON DUPLICATE KEY UPDATE
  password_hash = IF(id IN (1001, 1002, 1022, 1023), VALUES(password_hash), password_hash);

-- 球员档案：正式球员号码 21-35 唯一，外挂 36-40 不参与正式唯一约束
INSERT IGNORE INTO player
  (id, team_id, user_id, name, jersey, type, position, secondary_position, third_position, region, avatar_url, skill)
VALUES
  (1001, @team_id, 1001, '测试门将01', 21, 1, 0, NULL, NULL, '上海', NULL, 4),
  (1002, @team_id, 1002, '测试后卫01', 22, 1, 1, 2, 3, '上海', NULL, 4.25),
  (1003, @team_id, 1003, '测试后卫02', 23, 1, 1, NULL, NULL, '苏州', NULL, 3),
  (1004, @team_id, 1004, '测试后卫03', 24, 1, 1, NULL, NULL, '上海', NULL, 3),
  (1005, @team_id, 1005, '测试后卫04', 25, 1, 1, NULL, NULL, '南通', NULL, 4.50),
  (1006, @team_id, 1006, '测试中场01', 26, 1, 2, 3, 1, '上海', NULL, 4),
  (1007, @team_id, 1007, '测试中场02', 27, 1, 2, NULL, NULL, '上海', NULL, 3),
  (1008, @team_id, 1008, '测试中场03', 28, 1, 2, 1, 3, '杭州', NULL, 4),
  (1009, @team_id, 1009, '测试中场04', 29, 1, 2, NULL, NULL, '上海', NULL, 3),
  (1010, @team_id, 1010, '测试中场05', 30, 1, 2, NULL, NULL, '嘉兴', NULL, 3),
  (1011, @team_id, 1011, '测试前锋01', 31, 1, 3, 2, 1, '上海', NULL, 5),
  (1012, @team_id, 1012, '测试前锋02', 32, 1, 3, NULL, NULL, '昆山', NULL, 4.99),
  (1013, @team_id, 1013, '测试前锋03', 33, 1, 3, NULL, NULL, '上海', NULL, 3),
  (1014, @team_id, 1014, '测试前锋04', 34, 1, 3, NULL, NULL, '宁波', NULL, 3),
  (1015, @team_id, 1015, '测试中场06', 35, 1, 2, 1, 3, '上海', NULL, 2),
  (1016, @team_id, 1016, '测试外挂01', 36, 0, 3, NULL, NULL, '上海', NULL, 3),
  (1017, @team_id, 1017, '测试外挂02', 37, 0, 2, NULL, NULL, '苏州', NULL, 3),
  (1018, @team_id, 1018, '测试外挂03', 38, 0, 1, NULL, NULL, '上海', NULL, 2),
  (1019, @team_id, 1019, '测试外挂04', 39, 0, 0, NULL, NULL, '上海', NULL, 3),
  (1020, @team_id, 1020, '测试外挂05', 40, 0, 2, NULL, NULL, '南通', NULL, 2),
  (1022, @team_id, 1022, '测试管理员02', 47, 1, 0, NULL, NULL, '上海', NULL, 4),
  (1023, @team_id, 1023, '测试只读球员', 48, 1, 1, NULL, NULL, '上海', NULL, 3);

-- 用户角色：正式 -> PLAYER，外挂 -> GUEST；1001 叠加 ADMIN，用于后台审核/管理联调
INSERT IGNORE INTO user_role (user_id, role_id)
SELECT u.id, @player_role_id FROM app_user u WHERE u.id BETWEEN 1001 AND 1015;

INSERT IGNORE INTO user_role (user_id, role_id)
SELECT u.id, @guest_role_id FROM app_user u WHERE u.id BETWEEN 1016 AND 1020;

INSERT IGNORE INTO user_role (user_id, role_id) VALUES (1001, @admin_role_id);
INSERT IGNORE INTO user_role (user_id, role_id)
VALUES (1022, @player_role_id), (1022, @admin_role_id), (1023, @player_role_id);

-- B07 微信列：1003 预置已绑定状态；重放保持幂等，供球员页展示与解绑入口联调。
UPDATE app_user SET mp_openid = 'seed-openid-b07-1003' WHERE id = 1003;

-- B02 Playwright 黄金路径会创建无法通过接口删除的比赛；重放种子时清理，避免影响 C 端精确计数用例。
DELETE FROM team_match WHERE title LIKE 'E2E比赛%' OR title LIKE 'E2E基准%';

-- 四场测试比赛：1001 锁定（用于分组/阵容），1002 已结束（用于事件/考勤/统计），
-- 1003 开赛时间随脚本滚动（用于 C 端签到黄金路径），1004 进行中（用于 C 端事件黄金路径）
-- 1001 场时间随脚本执行滚动，保证 LOCKED 场次始终晚于 1005，首页 Hero 顺序稳定。
SET @locked_start = DATE_ADD(NOW(), INTERVAL 3 HOUR);

INSERT IGNORE INTO team_match
  (id, team_id, title, type, format, start_at, end_at, signup_deadline, cancel_lock,
   venue, competition, season, round, home_team_name, away_team_name, our_side,
   status, manual_status, capacity, guest_capacity, waitlist_capacity, include_guests,
   score_home, score_away, season_match_no, total_match_no, version, created_by)
VALUES
  (1001, @team_id, '橙队VS兰队', 1, '8人制',
   @locked_start, DATE_ADD(@locked_start, INTERVAL 2 HOUR),
   DATE_ADD(NOW(), INTERVAL 2 HOUR), DATE_ADD(NOW(), INTERVAL 150 MINUTE),
   '聚龙足球场', NULL, '2026', 1, '橙队', '兰队', NULL,
   2, 1, 30, 4, 2, 1, 0, 0, 1, 1, 0, 1001),
  (1002, @team_id, '橙队VS兰队', 1, '8人制',
   '2026-11-02 04:00:00', '2026-11-02 06:00:00', '2026-11-01 08:00:00', '2026-11-01 18:00:00',
   '聚龙足球场', NULL, '2026', 2, '橙队', '兰队', NULL,
   4, 0, 30, 4, 2, 1, 2, 2, 2, 2, 0, 1001);

-- 重放时 INSERT IGNORE 不更新既有行，单独把 1001 的滚动时间与状态写回。
UPDATE team_match
SET start_at = @locked_start,
    end_at = DATE_ADD(@locked_start, INTERVAL 2 HOUR),
    signup_deadline = DATE_ADD(NOW(), INTERVAL 2 HOUR),
    cancel_lock = DATE_ADD(NOW(), INTERVAL 150 MINUTE),
    status = 2, manual_status = 1, version = 0, is_deleted = 0
WHERE id = 1001;

-- 报名：1001 场 19 人（15 正式 + 4 外挂），1002 场 12 人（10 正式 + 2 外挂）
INSERT IGNORE INTO registration (match_id, player_id, type, status, registered_at)
SELECT 1001, id, type, 0, '2026-11-10 17:00:00'
FROM player WHERE id BETWEEN 1001 AND 1019;

-- 1001 场考勤由 B03 用例产生（含一键签到），重放时清空以恢复「未记录」初始态。
DELETE FROM attendance WHERE match_id = 1001;

INSERT IGNORE INTO registration (match_id, player_id, type, status, registered_at)
SELECT 1002, id, type, 0, '2026-10-25 17:00:00'
FROM player WHERE id BETWEEN 1001 AND 1010 OR id BETWEEN 1016 AND 1017;

-- 签到联调：1003 场开赛时间随脚本执行滚动到 2 小时后（跨午夜时封顶当天 23:30），
-- 保证 C 端 Playwright 黄金路径处于签到窗口内（窗口为比赛当天 00:00 至 23:59）。
-- 截止与锁定前置到过去，避免锁定未到达时窗口顺延。
SET @checkin_start = LEAST(DATE_ADD(NOW(), INTERVAL 2 HOUR), TIMESTAMP(DATE(NOW()), '23:30:00'));
SET @checkin_deadline = DATE_SUB(NOW(), INTERVAL 3 HOUR);
SET @checkin_lock = DATE_SUB(NOW(), INTERVAL 2 HOUR);
INSERT INTO team_match
  (id, team_id, title, type, format, start_at, end_at, signup_deadline, cancel_lock,
   venue, competition, season, round, home_team_name, away_team_name, our_side,
   status, manual_status, capacity, guest_capacity, waitlist_capacity, include_guests,
   score_home, score_away, season_match_no, total_match_no, version, created_by)
VALUES
  (1003, @team_id, 'M05签到联调赛', 1, '8人制',
   @checkin_start, DATE_ADD(@checkin_start, INTERVAL 2 HOUR),
   @checkin_deadline,
   @checkin_lock,
   '聚龙足球场', NULL, YEAR(NOW()), 3, '橙队', '兰队', NULL,
   2, 1, 30, 4, 2, 1, 0, 0, 3, 3, 0, 1001)
ON DUPLICATE KEY UPDATE
  start_at = VALUES(start_at), end_at = VALUES(end_at),
  signup_deadline = VALUES(signup_deadline), cancel_lock = VALUES(cancel_lock),
  season = VALUES(season), status = VALUES(status), manual_status = VALUES(manual_status),
  season_match_no = VALUES(season_match_no), total_match_no = VALUES(total_match_no),
  version = 0;

-- 1002（测试登录账号）在 1003 场确认报名；重跑脚本时重置考勤，保证签到黄金路径可重复执行。
INSERT INTO registration (match_id, player_id, type, status, registered_at)
VALUES (1003, 1002, 1, 0, NOW())
ON DUPLICATE KEY UPDATE status = 0, cancelled_at = NULL;

DELETE FROM attendance WHERE match_id = 1003 AND player_id = 1002;

-- 1004 进行中（C 端事件黄金路径）：1002 确认报名，重跑脚本时清空既有事件。
SET @event_start = DATE_SUB(NOW(), INTERVAL 1 HOUR);
INSERT INTO team_match
  (id, team_id, title, type, format, start_at, end_at, signup_deadline, cancel_lock,
   venue, competition, season, round, home_team_name, away_team_name, our_side,
   status, manual_status, capacity, guest_capacity, waitlist_capacity, include_guests,
   score_home, score_away, season_match_no, total_match_no, version, created_by)
VALUES
  (1004, @team_id, 'M06事件联调赛', 0, '8人制',
   @event_start, DATE_ADD(@event_start, INTERVAL 2 HOUR),
   DATE(@event_start),
   DATE_ADD(DATE(@event_start), INTERVAL 1 HOUR),
   '聚龙足球场', NULL, YEAR(NOW()), 4, '云河FC', '对手FC', 0,
   3, 1, 30, 4, 2, 1, 0, 0, 4, 4, 0, 1001)
ON DUPLICATE KEY UPDATE
  start_at = VALUES(start_at), end_at = VALUES(end_at),
  signup_deadline = VALUES(signup_deadline), cancel_lock = VALUES(cancel_lock),
  season = VALUES(season), status = VALUES(status), manual_status = VALUES(manual_status),
  season_match_no = VALUES(season_match_no), total_match_no = VALUES(total_match_no),
  version = 0;

INSERT INTO registration (match_id, player_id, type, status, registered_at)
VALUES (1004, 1002, 1, 0, NOW())
ON DUPLICATE KEY UPDATE status = 0, cancelled_at = NULL;

-- 事件与历史永久保留：仅软删除上一轮事件，使时间线与推导比分从空开始。
UPDATE match_event
SET is_deleted = 1, deleted_at = COALESCE(deleted_at, NOW())
WHERE match_id = 1004 AND is_deleted = 0;

-- 考勤：1002 场部分正常/缺勤/临时到场（1020 未报名，临时到场）
INSERT IGNORE INTO attendance (match_id, player_id, status, source, recorded_by)
VALUES
  (1002, 1001, 0, 0, NULL),
  (1002, 1002, 0, 0, NULL),
  (1002, 1003, 0, 1, 1001),
  (1002, 1004, 0, 0, NULL),
  (1002, 1005, 0, 0, NULL),
  (1002, 1006, 0, 0, NULL),
  (1002, 1007, 0, 0, NULL),
  (1002, 1008, 0, 0, NULL),
  (1002, 1009, 1, 2, NULL),
  (1002, 1010, 0, 1, 1001),
  (1002, 1016, 0, 0, NULL),
  (1002, 1017, 1, 2, NULL),
  (1002, 1020, 2, 1, 1001);

-- 事件：1002 场进球/乌龙/黄牌/换人
INSERT IGNORE INTO match_event
  (id, match_id, team, type, player_id, assist_player_id, in_player_id, out_player_id,
   minute, half, penalty, created_by, version)
VALUES
  (2001, 1002, 0, 0, 1002, 1003, NULL, NULL, 12, 0, 0, 1001, 0),
  (2002, 1002, 1, 0, 1016, NULL, NULL, NULL, 30, 0, 0, 1001, 0),
  (2003, 1002, 0, 1, 1004, NULL, NULL, NULL, 55, 1, 0, 1001, 0),
  (2004, 1002, 1, 3, 1017, NULL, NULL, NULL, 60, 1, 0, 1001, 0),
  (2005, 1002, 0, 2, NULL, NULL, 1007, 1008, 70, 1, 0, 1001, 0),
  (2006, 1002, 0, 0, 1002, NULL, NULL, NULL, 80, 1, 1, 1001, 0);

-- 事件历史：每个事件补一条 CREATE 记录（可重复执行时跳过已存在记录）
INSERT INTO event_history (event_id, action, after_json, actor_user_id)
SELECT e.id, 0,
       JSON_OBJECT('type', e.type, 'team', e.team, 'playerId', e.player_id,
                   'assistPlayerId', e.assist_player_id, 'inPlayerId', e.in_player_id,
                   'outPlayerId', e.out_player_id, 'minute', e.minute, 'half', e.half,
                   'penalty', e.penalty),
       e.created_by
FROM match_event e
WHERE e.match_id = 1002 AND e.id BETWEEN 2001 AND 2006
  AND NOT EXISTS (SELECT 1 FROM event_history h WHERE h.event_id = e.id AND h.action = 0);

-- 分组：1001 场 19 人，A/B 两队（用于阵容/分组联调）
INSERT IGNORE INTO match_grouping
  (id, match_id, manual_weight, auto_weight, roster_fingerprint, generated_at, saved_at, created_by)
VALUES
  (3001, 1001, 70.00, 30.00,
   SHA2('1001,1002,1003,1004,1005,1006,1007,1008,1009,1010,1011,1012,1013,1014,1015,1016,1017,1018,1019', 256),
   '2026-11-14 20:00:00', '2026-11-14 20:05:00', 1001);

INSERT IGNORE INTO match_grouping_player
  (grouping_id, player_id, team, manual_score, auto_score, final_score)
VALUES
  (3001, 1001, 0, 4.0, 4.10, 4.03),
  (3001, 1002, 0, 4.0, 4.20, 4.06),
  (3001, 1003, 0, 3.0, 3.50, 3.15),
  (3001, 1004, 0, 3.0, 3.20, 3.06),
  (3001, 1005, 0, 4.0, 4.00, 4.00),
  (3001, 1006, 0, 4.0, 4.30, 4.09),
  (3001, 1007, 0, 3.0, 3.10, 3.03),
  (3001, 1008, 0, 4.0, 3.90, 3.97),
  (3001, 1009, 0, 3.0, 3.00, 3.00),
  (3001, 1010, 0, 3.0, 2.90, 2.97),
  (3001, 1011, 1, 5.0, 4.80, 4.94),
  (3001, 1012, 1, 4.0, 4.10, 4.03),
  (3001, 1013, 1, 3.0, 3.20, 3.06),
  (3001, 1014, 1, 3.0, 3.00, 3.00),
  (3001, 1015, 1, 2.0, 2.80, 2.24),
  (3001, 1016, 1, 3.0, 3.40, 3.12),
  (3001, 1017, 1, 3.0, 3.20, 3.06),
  (3001, 1018, 1, 2.0, 2.50, 2.15),
  (3001, 1019, 1, 3.0, 3.10, 3.03);

-- 汇总统计：本赛季 20 名球员（出场按已结束的 1002 场考勤汇总；1001 场未结束，不计出场）
INSERT INTO player_stats_summary (team_id, player_id, season, appearances, goals, assists)
VALUES
  (@team_id, 1001, '2026', 1, 0, 0),
  (@team_id, 1002, '2026', 1, 2, 0),
  (@team_id, 1003, '2026', 1, 0, 1),
  (@team_id, 1004, '2026', 1, 0, 0),
  (@team_id, 1005, '2026', 1, 0, 0),
  (@team_id, 1006, '2026', 1, 0, 0),
  (@team_id, 1007, '2026', 1, 0, 0),
  (@team_id, 1008, '2026', 1, 0, 0),
  (@team_id, 1009, '2026', 0, 0, 0),
  (@team_id, 1010, '2026', 1, 0, 0),
  (@team_id, 1011, '2026', 0, 0, 0),
  (@team_id, 1012, '2026', 0, 0, 0),
  (@team_id, 1013, '2026', 0, 0, 0),
  (@team_id, 1014, '2026', 0, 0, 0),
  (@team_id, 1015, '2026', 0, 0, 0),
  (@team_id, 1016, '2026', 1, 1, 0),
  (@team_id, 1017, '2026', 0, 0, 0),
  (@team_id, 1018, '2026', 0, 0, 0),
  (@team_id, 1019, '2026', 0, 0, 0),
  (@team_id, 1020, '2026', 1, 0, 0)
ON DUPLICATE KEY UPDATE
  appearances = VALUES(appearances), goals = VALUES(goals), assists = VALUES(assists);

-- =========================================================================
-- BEGIN B3 C-A fixtures（票 01 独占；可重复执行复位通知/报名/邀请状态）
-- =========================================================================

-- 1) 1005 队内赛（最近可报名场次）：开赛 +1h、报名截止 +30min；重放复位 1002 的报名与考勤。
SET @b3_start = DATE_ADD(NOW(), INTERVAL 1 HOUR);

INSERT INTO team_match
  (id, team_id, title, type, format, start_at, end_at, signup_deadline, cancel_lock,
   venue, competition, season, round, home_team_name, away_team_name, our_side,
   status, manual_status, capacity, guest_capacity, waitlist_capacity, include_guests,
   score_home, score_away, season_match_no, total_match_no, version, created_by)
VALUES
  (1005, @team_id, 'B3首页联调赛', 1, '8人制',
   @b3_start, DATE_ADD(@b3_start, INTERVAL 2 HOUR),
   DATE_ADD(NOW(), INTERVAL 30 MINUTE),
   DATE_ADD(NOW(), INTERVAL 45 MINUTE),
   '聚龙足球场', NULL, YEAR(NOW()), 5, '橙队', '兰队', NULL,
   0, 0, 30, 4, 2, 1,
   NULL, NULL, 5, 5, 0, 1001)
ON DUPLICATE KEY UPDATE
  start_at = VALUES(start_at), end_at = VALUES(end_at),
  signup_deadline = VALUES(signup_deadline), cancel_lock = VALUES(cancel_lock),
  season = VALUES(season), status = 0, manual_status = 0,
  capacity = VALUES(capacity), guest_capacity = VALUES(guest_capacity),
  waitlist_capacity = VALUES(waitlist_capacity), include_guests = VALUES(include_guests),
  score_home = NULL, score_away = NULL,
  season_match_no = VALUES(season_match_no), total_match_no = VALUES(total_match_no),
  version = 0, is_deleted = 0;

DELETE FROM attendance WHERE match_id = 1005 AND player_id = 1002;
DELETE FROM registration WHERE match_id = 1005 AND player_id = 1002;

-- 1b) 1004 改为已结束：退出 upcoming；1005 保留为最近可报名场次（首页 Hero 取开赛时间最大的 1001，见 P-49）。
UPDATE team_match
SET status = 4, manual_status = 0,
    start_at = DATE_SUB(NOW(), INTERVAL 150 MINUTE),
    end_at = DATE_SUB(NOW(), INTERVAL 30 MINUTE),
    signup_deadline = DATE_SUB(NOW(), INTERVAL 180 MINUTE),
    cancel_lock = DATE_SUB(NOW(), INTERVAL 160 MINUTE)
WHERE id = 1004;

-- 2) 待审核账号 1021：status=0、GUEST、外挂球员；重放复位状态/角色并清理邀请使用。
INSERT INTO app_user (id, phone, password_hash, mp_openid, status)
VALUES (1021, '13910000021', '$2a$10$qmeKj/JGIZ0ySYfKgjile.pL0O8Z64ucVOfOEC83DlI4jP24hVcpC', NULL, 0)
ON DUPLICATE KEY UPDATE
  phone = VALUES(phone), password_hash = VALUES(password_hash), mp_openid = NULL,
  status = 0, is_deleted = 0;

INSERT INTO player
  (id, team_id, user_id, name, jersey, type, position, secondary_position, third_position, region,
   avatar_url, skill)
VALUES (1021, @team_id, 1021, '测试待审核01', NULL, 0, 2, 3, 0, '上海', NULL, 3)
ON DUPLICATE KEY UPDATE
  name = VALUES(name), jersey = VALUES(jersey), type = 0, position = 2,
  secondary_position = 3, third_position = 0, region = '上海', avatar_url = NULL, skill = 3.00, is_deleted = 0;

DELETE FROM user_role WHERE user_id = 1021 AND role_id <> @guest_role_id;
INSERT INTO user_role (user_id, role_id, is_deleted)
VALUES (1021, @guest_role_id, 0)
ON DUPLICATE KEY UPDATE is_deleted = 0;

DELETE FROM invite_use WHERE user_id = 1021;

-- 3) 球员 1030-1035：补 6 名正式中场，使中场组超过 10 人。
INSERT IGNORE INTO app_user (id, phone, password_hash, mp_openid, status)
VALUES
  (1030, '13910000030', NULL, NULL, 1),
  (1031, '13910000031', NULL, NULL, 1),
  (1032, '13910000032', NULL, NULL, 1),
  (1033, '13910000033', NULL, NULL, 1),
  (1034, '13910000034', NULL, NULL, 1),
  (1035, '13910000035', NULL, NULL, 1);

INSERT IGNORE INTO player
  (id, team_id, user_id, name, jersey, type, position, secondary_position, third_position, region,
   avatar_url, skill)
VALUES
  (1030, @team_id, 1030, '测试中场07', 41, 1, 2, NULL, NULL, '上海', NULL, 3),
  (1031, @team_id, 1031, '测试中场08', 42, 1, 2, NULL, NULL, '苏州', NULL, 3),
  (1032, @team_id, 1032, '测试中场09', 43, 1, 2, NULL, NULL, '上海', NULL, 4),
  (1033, @team_id, 1033, '测试中场10', 44, 1, 2, NULL, NULL, '杭州', NULL, 3),
  (1034, @team_id, 1034, '测试中场11', 45, 1, 2, NULL, NULL, '上海', NULL, 3),
  (1035, @team_id, 1035, '测试中场12', 46, 1, 2, NULL, NULL, '南通', NULL, 4);

INSERT IGNORE INTO user_role (user_id, role_id)
SELECT id, @player_role_id FROM app_user WHERE id BETWEEN 1030 AND 1035;

-- 4) 通知 4001-4012（user 1002）：类型 0/1/7/8/9/10 混合；4001-4007 未读、4008-4012 已读。
INSERT INTO notification (id, user_id, type, title, body, ref_type, ref_id, read_at, created_at)
VALUES
  (4001, 1002, 0, '报名成功',
   '你已成功报名「B3首页联调赛」，请留意赛前通知。', 'MATCH', 1005, NULL,
   DATE_SUB(NOW(), INTERVAL 12 MINUTE)),
  (4002, 1002, 1, '候补递补成功',
   '你已递补为「B3首页联调赛」的正式报名，请留意赛前通知。', 'MATCH', 1005, NULL,
   DATE_SUB(NOW(), INTERVAL 11 MINUTE)),
  (4003, 1002, 7, '比赛延期',
   '「M05签到联调赛」已延期，请留意新的开赛时间。', 'MATCH', 1003, NULL,
   DATE_SUB(NOW(), INTERVAL 10 MINUTE)),
  (4004, 1002, 8, '比赛取消',
   '「M06事件联调赛」已取消：场地原因。', 'MATCH', 1004, NULL,
   DATE_SUB(NOW(), INTERVAL 9 MINUTE)),
  (4005, 1002, 9, '角色变更',
   '你的角色已更新：PLAYER', 'USER', 1002, NULL,
   DATE_SUB(NOW(), INTERVAL 8 MINUTE)),
  (4006, 1002, 10, '账号审核通过',
   '你的账号已通过审核，现在可以报名参加比赛', 'USER', 1002, NULL,
   DATE_SUB(NOW(), INTERVAL 7 MINUTE)),
  (4007, 1002, 0, '报名成功',
   '你已成功报名「M05签到联调赛」，请留意赛前通知。', 'MATCH', 1003, NULL,
   DATE_SUB(NOW(), INTERVAL 6 MINUTE)),
  (4008, 1002, 1, '候补递补成功',
   '你已递补为「M06事件联调赛」的正式报名，请留意赛前通知。', 'MATCH', 1004,
   DATE_SUB(NOW(), INTERVAL 5 MINUTE), DATE_SUB(NOW(), INTERVAL 5 MINUTE)),
  (4009, 1002, 7, '比赛延期',
   '「M06事件联调赛」已延期，请留意新的开赛时间。', 'MATCH', 1004,
   DATE_SUB(NOW(), INTERVAL 4 MINUTE), DATE_SUB(NOW(), INTERVAL 4 MINUTE)),
  (4010, 1002, 8, '比赛取消',
   '「M05签到联调赛」已取消：天气原因。', 'MATCH', 1003,
   DATE_SUB(NOW(), INTERVAL 3 MINUTE), DATE_SUB(NOW(), INTERVAL 3 MINUTE)),
  (4011, 1002, 9, '角色变更',
   '你的角色已更新：PLAYER、GUEST', 'USER', 1002,
   DATE_SUB(NOW(), INTERVAL 2 MINUTE), DATE_SUB(NOW(), INTERVAL 2 MINUTE)),
  (4012, 1002, 10, '账号审核通过',
   '你的账号已通过审核，现在可以报名参加比赛', 'USER', 1002,
   DATE_SUB(NOW(), INTERVAL 1 MINUTE), DATE_SUB(NOW(), INTERVAL 1 MINUTE))
ON DUPLICATE KEY UPDATE
  user_id = VALUES(user_id), type = VALUES(type), title = VALUES(title), body = VALUES(body),
  ref_type = VALUES(ref_type), ref_id = VALUES(ref_id), read_at = VALUES(read_at),
  created_at = VALUES(created_at), is_deleted = 0;

-- 5) 邀请 5001-5005：有效入队、有效比赛、过期、撤销、用尽；重放先清理使用记录再重建。
DELETE FROM invite_use
WHERE invite_id BETWEEN 5001 AND 5005
   OR invite_id IN (
     SELECT id FROM invite_link
     WHERE token_hash IN (
       SHA2('B3-INVITE-TEAM', 256), SHA2('B3-INVITE-MATCH', 256),
       SHA2('B3-INVITE-EXPIRED', 256), SHA2('B3-INVITE-REVOKED', 256),
       SHA2('B3-INVITE-EXHAUSTED', 256)
     )
   );

DELETE FROM invite_link
WHERE id BETWEEN 5001 AND 5005
   OR token_hash IN (
     SHA2('B3-INVITE-TEAM', 256), SHA2('B3-INVITE-MATCH', 256),
     SHA2('B3-INVITE-EXPIRED', 256), SHA2('B3-INVITE-REVOKED', 256),
     SHA2('B3-INVITE-EXHAUSTED', 256)
   );

INSERT INTO invite_link
  (id, team_id, type, token_hash, match_id, inviter_user_id, expires_at, max_uses,
   used_count, status, revoked_at, created_at)
VALUES
  (5001, @team_id, 0, SHA2('B3-INVITE-TEAM', 256), NULL, 1002,
   DATE_ADD(NOW(), INTERVAL 7 DAY), NULL, 0, 0, NULL, NOW()),
  (5002, @team_id, 1, SHA2('B3-INVITE-MATCH', 256), 1005, 1002,
   DATE_ADD(NOW(), INTERVAL 7 DAY), NULL, 0, 0, NULL, NOW()),
  (5003, @team_id, 0, SHA2('B3-INVITE-EXPIRED', 256), NULL, 1002,
   DATE_SUB(NOW(), INTERVAL 1 DAY), NULL, 0, 0, NULL,
   DATE_SUB(NOW(), INTERVAL 8 DAY)),
  (5004, @team_id, 0, SHA2('B3-INVITE-REVOKED', 256), NULL, 1002,
   DATE_ADD(NOW(), INTERVAL 7 DAY), NULL, 0, 1,
   DATE_SUB(NOW(), INTERVAL 1 HOUR), DATE_SUB(NOW(), INTERVAL 1 DAY)),
  (5005, @team_id, 0, SHA2('B3-INVITE-EXHAUSTED', 256), NULL, 1002,
   DATE_ADD(NOW(), INTERVAL 7 DAY), 1, 1, 0, NULL,
   DATE_SUB(NOW(), INTERVAL 1 DAY));

-- END B3 C-A fixtures

-- =========================================================================
-- BEGIN B4 C-B fixtures（票 01 独占；可重复执行复位 C03 报名/状态）
-- =========================================================================

-- 1) 外挂账号 1016 增加测试密码，用于 C03 外挂可见性用例。
UPDATE app_user
SET password_hash = '$2a$10$qmeKj/JGIZ0ySYfKgjile.pL0O8Z64ucVOfOEC83DlI4jP24hVcpC',
    status = 1, is_deleted = 0
WHERE id = 1016;

-- 重放前把外挂球员复位为 GUEST 类型，避免上一轮转正/角色用例留下残渣。
UPDATE player
SET type = 0, is_deleted = 0
WHERE id BETWEEN 1016 AND 1020;

DELETE FROM user_role WHERE user_id = 1016 AND role_id <> @guest_role_id;
INSERT INTO user_role (user_id, role_id, is_deleted)
VALUES (1016, @guest_role_id, 0)
ON DUPLICATE KEY UPDATE is_deleted = 0;

-- 2) 1005 报名→取消黄金路径：1023 报名后取消时真实递补 1011（最早正式候补）。
DELETE FROM attendance WHERE match_id = 1005 AND player_id IN (1011, 1016, 1023);
DELETE FROM registration WHERE match_id = 1005 AND player_id IN (1011, 1016, 1023);
INSERT INTO registration (match_id, player_id, type, status, registered_at)
VALUES (1005, 1011, 1, 1, '2026-11-13 17:00:00');

-- 3) 1002 名单分段与 B03 返回递补：复位状态/报名；
--    1011 保持最早候补，管理员移除 1002 的正式报名后递补到正式段。
UPDATE team_match
SET status = 4, manual_status = 0, version = 0, is_deleted = 0
WHERE id = 1002;

DELETE FROM registration WHERE match_id = 1002 AND player_id IN (1002, 1011);
INSERT INTO registration (match_id, player_id, type, status, registered_at)
VALUES
  (1002, 1002, 1, 0, '2026-10-25 17:00:00'),
  (1002, 1011, 1, 1, '2026-10-26 17:00:00');

-- END B4 C-B fixtures

-- ==== B10 操作日志 fixtures ====
-- BEGIN B10 audit fixtures
-- 6001 的 before/after 故意包含手机号原文，用于验证响应层脱敏；6003 使用未知动作/对象类型验证原值回退。
DELETE FROM audit_log WHERE id BETWEEN 6001 AND 6003;

INSERT INTO audit_log
  (id, team_id, actor_user_id, actor_name, action, target_type, target_id,
   before_json, after_json, request_id, ip, created_at, operated_at)
VALUES
  (6001, @team_id, 1001, 'E2E审计员', 'SETTINGS_UPDATE', 'SETTINGS', @team_id,
   JSON_OBJECT('maxPlayers', 30, 'phone', '13900000001'),
   JSON_OBJECT('maxPlayers', 31, 'phone', '13900000001'),
   'e2e-audit-settings', '203.0.113.24', NOW(3) - INTERVAL 3 MINUTE,
   NOW(3) - INTERVAL 3 MINUTE),
  (6002, @team_id, 1002, '测试球员', 'MATCH_CREATE', 'MATCH', 1001,
   NULL, JSON_OBJECT('title', '橙队VS兰队'), 'e2e-audit-match', '203.0.113.25',
   NOW(3) - INTERVAL 2 MINUTE, NOW(3) - INTERVAL 2 MINUTE),
  (6003, @team_id, NULL, NULL, 'E2E_UNKNOWN_ACTION', 'UNKNOWN_TARGET', NULL,
   NULL, NULL, 'e2e-audit-unknown', '203.0.113.26',
   NOW(3) - INTERVAL 1 MINUTE, NULL);
-- END B10 audit fixtures

-- =========================================================================
-- BEGIN 报名满员 fixture（1006 场：正式 30/30、外挂 4/4、候补 2/2）
-- =========================================================================

-- 1) 新增 20 名正式球员 1040-1059：号码 49-68 不与现有正式号码冲突；
--    位置为门将 2、后卫 6、中场 7、前锋 5。测试库若已运行期占用该号段，INSERT IGNORE 会跳过。
INSERT IGNORE INTO app_user (id, phone, password_hash, mp_openid, status)
VALUES
  (1040, '13910000040', NULL, NULL, 1),
  (1041, '13910000041', NULL, NULL, 1),
  (1042, '13910000042', NULL, NULL, 1),
  (1043, '13910000043', NULL, NULL, 1),
  (1044, '13910000044', NULL, NULL, 1),
  (1045, '13910000045', NULL, NULL, 1),
  (1046, '13910000046', NULL, NULL, 1),
  (1047, '13910000047', NULL, NULL, 1),
  (1048, '13910000048', NULL, NULL, 1),
  (1049, '13910000049', NULL, NULL, 1),
  (1050, '13910000050', NULL, NULL, 1),
  (1051, '13910000051', NULL, NULL, 1),
  (1052, '13910000052', NULL, NULL, 1),
  (1053, '13910000053', NULL, NULL, 1),
  (1054, '13910000054', NULL, NULL, 1),
  (1055, '13910000055', NULL, NULL, 1),
  (1056, '13910000056', NULL, NULL, 1),
  (1057, '13910000057', NULL, NULL, 1),
  (1058, '13910000058', NULL, NULL, 1),
  (1059, '13910000059', NULL, NULL, 1);

INSERT IGNORE INTO player
  (id, team_id, user_id, name, jersey, type, position, secondary_position, third_position, region,
   avatar_url, skill)
VALUES
  (1040, @team_id, 1040, '测试正式球员01', 49, 1, 0, NULL, NULL, '上海', NULL, 3.00),
  (1041, @team_id, 1041, '测试正式球员02', 50, 1, 0, NULL, NULL, '苏州', NULL, 2.50),
  (1042, @team_id, 1042, '测试正式球员03', 51, 1, 1, NULL, NULL, '杭州', NULL, 3.25),
  (1043, @team_id, 1043, '测试正式球员04', 52, 1, 1, NULL, NULL, '南通', NULL, 3.00),
  (1044, @team_id, 1044, '测试正式球员05', 53, 1, 1, NULL, NULL, '嘉兴', NULL, 4.00),
  (1045, @team_id, 1045, '测试正式球员06', 54, 1, 1, NULL, NULL, '上海', NULL, 3.50),
  (1046, @team_id, 1046, '测试正式球员07', 55, 1, 1, NULL, NULL, '苏州', NULL, 2.75),
  (1047, @team_id, 1047, '测试正式球员08', 56, 1, 1, NULL, NULL, '杭州', NULL, 3.25),
  (1048, @team_id, 1048, '测试正式球员09', 57, 1, 2, NULL, NULL, '南通', NULL, 4.25),
  (1049, @team_id, 1049, '测试正式球员10', 58, 1, 2, NULL, NULL, '嘉兴', NULL, 3.00),
  (1050, @team_id, 1050, '测试正式球员11', 59, 1, 2, NULL, NULL, '上海', NULL, 3.75),
  (1051, @team_id, 1051, '测试正式球员12', 60, 1, 2, NULL, NULL, '苏州', NULL, 3.50),
  (1052, @team_id, 1052, '测试正式球员13', 61, 1, 2, NULL, NULL, '杭州', NULL, 2.50),
  (1053, @team_id, 1053, '测试正式球员14', 62, 1, 2, NULL, NULL, '南通', NULL, 4.00),
  (1054, @team_id, 1054, '测试正式球员15', 63, 1, 2, NULL, NULL, '嘉兴', NULL, 3.25),
  (1055, @team_id, 1055, '测试正式球员16', 64, 1, 3, NULL, NULL, '上海', NULL, 4.50),
  (1056, @team_id, 1056, '测试正式球员17', 65, 1, 3, NULL, NULL, '苏州', NULL, 3.75),
  (1057, @team_id, 1057, '测试正式球员18', 66, 1, 3, NULL, NULL, '杭州', NULL, 3.00),
  (1058, @team_id, 1058, '测试正式球员19', 67, 1, 3, NULL, NULL, '南通', NULL, 2.75),
  (1059, @team_id, 1059, '测试正式球员20', 68, 1, 3, NULL, NULL, '嘉兴', NULL, 4.25);

-- P-191 固定小组演示/测试数据：全部正式球员插入后补齐缺失的三级位置（互不相同），保留已有值；P-283 后二级/三级位置选填，不再作为公示前置。
UPDATE player
SET secondary_position = CASE position WHEN 0 THEN 1 WHEN 1 THEN 2 WHEN 2 THEN 3 WHEN 3 THEN 1 END
WHERE team_id = @team_id AND type = 1 AND is_deleted = 0 AND secondary_position IS NULL
  AND user_id IN (SELECT id FROM app_user WHERE status = 1);

UPDATE player
SET third_position = CASE
    WHEN position = 0 AND secondary_position = 1 THEN 2
    WHEN position = 0 AND secondary_position = 2 THEN 1
    WHEN position = 0 AND secondary_position = 3 THEN 1
    WHEN position = 1 AND secondary_position = 0 THEN 2
    WHEN position = 1 AND secondary_position = 2 THEN 0
    WHEN position = 1 AND secondary_position = 3 THEN 0
    WHEN position = 2 AND secondary_position = 0 THEN 1
    WHEN position = 2 AND secondary_position = 1 THEN 0
    WHEN position = 2 AND secondary_position = 3 THEN 0
    WHEN position = 3 AND secondary_position = 0 THEN 1
    WHEN position = 3 AND secondary_position = 1 THEN 0
    WHEN position = 3 AND secondary_position = 2 THEN 0
    ELSE 0 END
WHERE team_id = @team_id AND type = 1 AND is_deleted = 0 AND third_position IS NULL
  AND user_id IN (SELECT id FROM app_user WHERE status = 1);

INSERT IGNORE INTO user_role (user_id, role_id)
SELECT id, @player_role_id FROM app_user WHERE id BETWEEN 1040 AND 1059;

-- 2) 1006 场：队内赛、报名中，名额 30/4/2；重放复位时间、状态、容量与场次号。
--    历史执行若因场次号冲突把同名比赛生成到其他自增 ID，这里先清理脚本自身产生的重复行，
--    否则 INSERT 1006 会命中 uk_match_season_no/uk_match_total_no 并转为更新那一行。
DELETE FROM attendance WHERE match_id IN (
  SELECT id FROM team_match WHERE title = '报名满员联调赛' AND id <> 1006
);
DELETE FROM registration WHERE match_id IN (
  SELECT id FROM team_match WHERE title = '报名满员联调赛' AND id <> 1006
);
DELETE FROM team_match WHERE title = '报名满员联调赛' AND id <> 1006;

SET @full_start = DATE_ADD(NOW(), INTERVAL 2 DAY);

INSERT INTO team_match
  (id, team_id, title, type, format, start_at, end_at, signup_deadline, cancel_lock,
   venue, competition, season, round, home_team_name, away_team_name, our_side,
   status, manual_status, capacity, guest_capacity, waitlist_capacity, include_guests,
   score_home, score_away, season_match_no, total_match_no, version, created_by)
VALUES
  (1006, @team_id, '报名满员联调赛', 1, '8人制',
   @full_start, DATE_ADD(@full_start, INTERVAL 2 HOUR),
   DATE_ADD(NOW(), INTERVAL 1 DAY),
   DATE_ADD(DATE_ADD(NOW(), INTERVAL 1 DAY), INTERVAL 30 MINUTE),
   '聚龙足球场', NULL, YEAR(NOW()), 6, '橙队', '兰队', NULL,
   0, 0, 30, 4, 2, 1,
   NULL, NULL, 6, 6, 0, 1001)
ON DUPLICATE KEY UPDATE
  title = VALUES(title), start_at = VALUES(start_at), end_at = VALUES(end_at),
  signup_deadline = VALUES(signup_deadline), cancel_lock = VALUES(cancel_lock),
  venue = VALUES(venue), season = VALUES(season), round = VALUES(round),
  status = 0, manual_status = 0,
  capacity = VALUES(capacity), guest_capacity = VALUES(guest_capacity),
  waitlist_capacity = VALUES(waitlist_capacity), include_guests = VALUES(include_guests),
  score_home = NULL, score_away = NULL,
  season_match_no = VALUES(season_match_no), total_match_no = VALUES(total_match_no),
  version = 0, is_deleted = 0;

-- 3) 报名：先清空该场报名/考勤，保证重放后名额与状态确定。
DELETE FROM attendance WHERE match_id = 1006;
DELETE FROM registration WHERE match_id = 1006;

-- 正式确认 30 人：1001-1010 + 1040-1059，占满 capacity=30。
INSERT INTO registration (match_id, player_id, type, status, registered_at)
SELECT 1006, id, type, 0, DATE_SUB(NOW(), INTERVAL 2 DAY)
FROM player
WHERE id BETWEEN 1001 AND 1010 OR id BETWEEN 1040 AND 1059;

-- 正式候补 2 人：1011 早于 1012，占满 waitlist_capacity=2。
INSERT INTO registration (match_id, player_id, type, status, registered_at)
VALUES
  (1006, 1011, 1, 1, DATE_SUB(NOW(), INTERVAL 1 DAY)),
  (1006, 1012, 1, 1, DATE_SUB(NOW(), INTERVAL 23 HOUR));

-- 外挂确认 4 人：1016-1019，占满 guest_capacity=4。
INSERT INTO registration (match_id, player_id, type, status, registered_at)
SELECT 1006, id, type, 0, DATE_SUB(NOW(), INTERVAL 2 DAY)
FROM player
WHERE id BETWEEN 1016 AND 1019;

-- END 报名满员 fixture

-- =========================================================================
-- BEGIN 赞助 fixtures（C16 公开赞助墙 / B15 管理 / MP18）
-- =========================================================================
-- 固定 id 2001–2005，创建/修改人为测试管理员 1001，覆盖三个等级与组内排序：
--   白金 1 条、黄金 2 条（含空简介）、特别支持 2 条（含空简介）。
-- logo_object_key 按 sponsor/{userId}/{ULID}.{ext} 布局填测试键，脚本不回填 OSS 对象；
-- 图片加载失败时 C16/MP18 按设计回退显示名称占位，需要真实 Logo 请经 B15 更换。
INSERT INTO sponsor
  (id, team_id, name, tier, logo_object_key, description, sort_order, created_by, updated_by)
VALUES
  (2001, @team_id, '云河体育', 0, 'sponsor/1001/01JQZ8K3M4N5P6Q7R8S9T0VWX1.png',
   '长期支持球队装备与训练保障，陪伴云河FC征战每一个赛季。', 0, 1001, 1001),
  (2002, @team_id, '海港建设', 1, 'sponsor/1001/01JQZ8K3M4N5P6Q7R8S9T0VWX2.png',
   '主场围栏与赛事物资支持。', 0, 1001, 1001),
  (2003, @team_id, '城北联', 1, 'sponsor/1001/01JQZ8K3M4N5P6Q7R8S9T0VWX3.png',
   '', 1, 1001, 1001),
  (2004, @team_id, '老街咖啡', 2, 'sponsor/1001/01JQZ8K3M4N5P6Q7R8S9T0VWX4.png',
   '', 0, 1001, 1001),
  (2005, @team_id, '星河影像', 2, 'sponsor/1001/01JQZ8K3M4N5P6Q7R8S9T0VWX5.png',
   '比赛跟拍与精彩集锦。', 1, 1001, 1001)
ON DUPLICATE KEY UPDATE
  team_id = VALUES(team_id), name = VALUES(name), tier = VALUES(tier),
  logo_object_key = VALUES(logo_object_key), description = VALUES(description),
  sort_order = VALUES(sort_order), updated_by = VALUES(updated_by), is_deleted = 0;

-- END 赞助 fixtures

-- =========================================================================
-- BEGIN 公共消息 fixtures（C01/MP06 顶部公告条 / B18 消息中心）
-- =========================================================================
-- 固定 id 2101–2104，创建/修改人为测试管理员 1001：
--   2101/2102 已发布（公告条按 published_at 倒序展示），2103 草稿、2104 已下架（C 端均不可见）。
INSERT INTO message
  (id, team_id, title, content, status, published_at, created_by, updated_by)
VALUES
  (2101, @team_id, '本周六比赛改到周日 14:00',
   '因场地原因，本周六队内赛调整到周日 14:00，请留意报名截止时间。', 1, NOW(3), 1001, 1001),
  (2102, @team_id, '队服订购截止本周五',
   '新赛季队服订购本周五 20:00 截止，需要订购的队友请在群内接龙。', 1,
   NOW(3) - INTERVAL 1 DAY, 1001, 1001),
  (2103, @team_id, '草稿：年度总结会',
   '年度总结会时间待定。', 0, NULL, 1001, 1001),
  (2104, @team_id, '已下架示例',
   '该消息已下架，不应出现在首页公告条。', 2,
   NOW(3) - INTERVAL 2 DAY, 1001, 1001)
ON DUPLICATE KEY UPDATE
  team_id = VALUES(team_id), title = VALUES(title), content = VALUES(content),
  status = VALUES(status), published_at = VALUES(published_at),
  updated_by = VALUES(updated_by), is_deleted = 0;

-- END 公共消息 fixtures

COMMIT;

-- 说明：
-- 1. 本脚本只用于测试库；执行前请确认 schema.sql 已执行。
-- 2. 若已有同号球队/角色，会复用；球员/比赛使用 1000+ ID，避免与常规自增数据冲突。
-- 3. 1001/1002 的测试密码为 Passw0rd!；重跑脚本只会覆盖这两个账号的密码哈希，其余账号保持不变。
-- 4. 1001 场为状态 2（锁定）+ 已保存分组，可用于阵容/分组联调；1002 场为状态 4（已结束），可用于事件/考勤/统计联调；
--    1003 场为状态 2（锁定）、开赛时间随脚本滚动到 2 小时后，用于 C 端签到黄金路径。
-- 5. 1006 场为状态 0（报名中），正式 30/30、外挂 4/4、候补 2/2，用于满员报名联调；
--    重放会先清空该场报名/考勤再重建，保证名额与状态确定。
-- 6. 赞助 2001–2005 覆盖白金/黄金/特别支持三级与组内排序（部分简介为空）；
--    Logo 为测试对象键，OSS 中无对应文件时页面回退显示名称占位。
-- 7. 公共消息 2101–2104 覆盖已发布/草稿/已下架；重放会复位状态，供 C01/MP06 公告条与 B18 走查。
