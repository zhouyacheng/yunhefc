-- 新系统 11-22 之后的 2026 赛季统计；须先通过 03 且汇总任务已运行。
SELECT player_id, appearances, goals, assists
FROM player_stats_summary
WHERE team_id = @team_id
  AND season = '2026'
  AND is_deleted = 0
ORDER BY player_id;
