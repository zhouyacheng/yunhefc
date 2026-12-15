-- 旧库（football_manager）只读提取：2024-01-01 至 2026-11-22，按比赛日期拆分赛季。
-- 口径与旧接口一致，但出场按场次去重、进球/助攻排除乌龙。
WITH matches AS (
    SELECT id, match_name, YEAR(`date`) AS season
    FROM matchmaininfo
    WHERE `date` >= @window_start AND `date` < @window_end_exclusive
),
appearances AS (
    SELECT s.player_id AS legacy_player_id, m.season, COUNT(DISTINCT s.match_name) AS appearances,
           0 AS goals, 0 AS assists
    FROM matchsubinfo1 s
    JOIN matches m ON m.match_name = s.match_name
    WHERE s.player_id IS NOT NULL AND COALESCE(s.player_name, '') NOT LIKE '%外挂%'
    GROUP BY s.player_id, m.season
),
goals AS (
    SELECT CAST(e.scorer AS UNSIGNED) AS legacy_player_id, m.season, 0 AS appearances,
           COUNT(*) AS goals, 0 AS assists
    FROM matchsubinfo2 e
    JOIN matches m ON m.id = e.match_id
    JOIN playerinfo p ON p.id = CAST(e.scorer AS UNSIGNED)
    WHERE e.scorer REGEXP '^[0-9]+$' AND COALESCE(e.own_goal, 0) = 0
      AND p.name NOT LIKE '%外挂%'
    GROUP BY CAST(e.scorer AS UNSIGNED), m.season
),
assists AS (
    SELECT CAST(e.assist AS UNSIGNED) AS legacy_player_id, m.season, 0 AS appearances,
           0 AS goals, COUNT(*) AS assists
    FROM matchsubinfo2 e
    JOIN matches m ON m.id = e.match_id
    JOIN playerinfo p ON p.id = CAST(e.assist AS UNSIGNED)
    WHERE e.assist REGEXP '^[0-9]+$' AND COALESCE(e.own_goal, 0) = 0
      AND p.name NOT LIKE '%外挂%'
    GROUP BY CAST(e.assist AS UNSIGNED), m.season
),
combined AS (
    SELECT * FROM appearances
    UNION ALL SELECT * FROM goals
    UNION ALL SELECT * FROM assists
)
SELECT c.legacy_player_id, p.name AS legacy_name, c.season,
       SUM(c.appearances) AS appearances, SUM(c.goals) AS goals, SUM(c.assists) AS assists
FROM combined c
JOIN playerinfo p ON p.id = c.legacy_player_id
GROUP BY c.legacy_player_id, p.name, c.season
ORDER BY c.season, c.legacy_player_id;
