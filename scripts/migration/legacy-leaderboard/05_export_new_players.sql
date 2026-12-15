-- 导出新库球员清单，供 build_import_sql.py 校验映射目标存在、正式且账号 ACTIVE。
SELECT p.id, p.team_id, p.name, p.jersey, p.type, p.is_deleted,
       u.status AS account_status
FROM player p
JOIN app_user u ON u.id = p.user_id
WHERE p.team_id = @team_id
ORDER BY p.id;
