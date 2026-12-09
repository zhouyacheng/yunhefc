-- 管理后台定时任务调度（P-209）：新增权限码 job:manage:any 并授予 ADMIN，权限码总数 43 -> 44。
-- V3 已应用不可改；角色授权按权限 code 关联，不依赖固定角色 ID。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO permission (code, name, resource, action, scope)
VALUES
    ('job:manage:any', '查看、编辑 cron、启用/停用内置定时任务；jobs 分区准入', 'job', 'manage', 'any')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    resource = VALUES(resource),
    action = VALUES(action),
    scope = VALUES(scope);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'job:manage:any'
WHERE r.team_id = @team_id AND r.code = 'ADMIN';
