-- 新库预检：旧区间（2024-01-01 至 2026-11-22）内不得已有比赛；
-- 11-22 之后允许存在，后续用 06 导出并从旧系统全年数据中扣除。
SELECT id, title, season, start_at, status
FROM team_match
WHERE team_id = @team_id
  AND is_deleted = 0
  AND start_at < @window_end_exclusive
ORDER BY start_at;
