-- 所有步骤共用；每条 mysql 命令先加载本文件，保证起止日期、球队与 source 只有一处。
SET @window_start = '2024-01-01';
SET @window_end_exclusive = '2026-11-23';
SET @team_id = 1;
SET @source = 'legacy_leaderboard_2024_2026';
