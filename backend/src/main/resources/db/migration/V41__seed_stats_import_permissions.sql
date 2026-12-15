SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO permission (code, name, resource, action, scope)
VALUES
    ('stats:manage:any', '管理历史排行榜导入数据（新增/编辑/删除）；statsimports 分区准入',
     'stats', 'manage', 'any')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    resource = VALUES(resource),
    action = VALUES(action),
    scope = VALUES(scope);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'stats:manage:any'
WHERE r.team_id = @team_id AND r.code = 'ADMIN';
