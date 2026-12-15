-- 任一行非零都必须人工确认后再继续。
-- 1) 区间内同名比赛：出场只能按 match_name 关联，同名会让场次含义不清。
SELECT COUNT(*) AS duplicate_match_names
FROM (
    SELECT match_name
    FROM matchmaininfo
    WHERE `date` >= @window_start AND `date` < @window_end_exclusive
    GROUP BY match_name HAVING COUNT(*) > 1
) t;

-- 2) 区间内重复报名：同一球员同一比赛出现多行。
SELECT s.match_name, s.player_id, COUNT(*) AS rows_count
FROM matchsubinfo1 s
JOIN matchmaininfo m ON m.match_name = s.match_name
WHERE m.`date` >= @window_start AND m.`date` < @window_end_exclusive
GROUP BY s.match_name, s.player_id HAVING COUNT(*) > 1;

-- 3) 孤立报名：找不到对应比赛。
SELECT s.id, s.match_name, s.player_id
FROM matchsubinfo1 s
LEFT JOIN matchmaininfo m ON m.match_name = s.match_name
WHERE m.id IS NULL;

-- 4) 孤立进球/助攻：找不到对应比赛。
SELECT e.id, e.match_id
FROM matchsubinfo2 e
LEFT JOIN matchmaininfo m ON m.id = e.match_id
WHERE m.id IS NULL;

-- 5) 报名行球员为空或不在旧球员表。
SELECT s.id, s.match_name, s.player_id
FROM matchsubinfo1 s
JOIN matchmaininfo m ON m.match_name = s.match_name
WHERE m.`date` >= @window_start AND m.`date` < @window_end_exclusive
  AND (s.player_id IS NULL OR s.player_id NOT IN (SELECT id FROM playerinfo));

-- 6) 进球/助攻里的非数字或找不到的球员。
SELECT e.id, e.scorer, e.assist
FROM matchsubinfo2 e
JOIN matchmaininfo m ON m.id = e.match_id
WHERE m.`date` >= @window_start AND m.`date` < @window_end_exclusive
  AND (
    (e.scorer IS NOT NULL AND e.scorer <> '' AND
      (e.scorer NOT REGEXP '^[0-9]+$' OR CAST(e.scorer AS UNSIGNED) NOT IN (SELECT id FROM playerinfo)))
    OR
    (e.assist IS NOT NULL AND e.assist <> '' AND
      (e.assist NOT REGEXP '^[0-9]+$' OR CAST(e.assist AS UNSIGNED) NOT IN (SELECT id FROM playerinfo)))
  );

-- 7) 日期为空，无法归入赛季。
SELECT id, match_name FROM matchmaininfo WHERE `date` IS NULL;
