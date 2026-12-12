-- 报名截止/锁定改为开赛前一天 20:00 / 20:01（P-214，2026-12-12）。
-- start_at 存 Asia/Shanghai 墙钟，直接取日期减一天后置时刻。
-- 仅回填未伪删除、未开赛且处于报名中/报名截止/锁定的比赛；已延期/已取消/进行中/已结束保持原值，
-- 避免覆盖待重新排期场次与终态历史数据。
SET time_zone = '+08:00';

UPDATE team_match
SET signup_deadline = TIMESTAMP(DATE(start_at) - INTERVAL 1 DAY, '20:00:00'),
    cancel_lock = TIMESTAMP(DATE(start_at) - INTERVAL 1 DAY, '20:01:00')
WHERE is_deleted = 0
  AND status IN (0, 1, 2)
  AND start_at > NOW(3)
  AND (signup_deadline <> TIMESTAMP(DATE(start_at) - INTERVAL 1 DAY, '20:00:00')
       OR cancel_lock <> TIMESTAMP(DATE(start_at) - INTERVAL 1 DAY, '20:01:00'));
