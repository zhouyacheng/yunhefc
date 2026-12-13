SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO permission (code, name, resource, action, scope)
VALUES
    ('message:manage:any', '维护公共消息（创建/编辑/发布/下架/删除）；messages 分区准入',
     'message', 'manage', 'any')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    resource = VALUES(resource),
    action = VALUES(action),
    scope = VALUES(scope);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'message:manage:any'
WHERE r.team_id = @team_id AND r.code = 'ADMIN';
