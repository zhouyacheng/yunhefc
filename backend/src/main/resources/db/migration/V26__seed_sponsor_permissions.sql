-- 赞助（M19，P-187）：1 个权限码与角色授权，权限码总数 40 -> 41。
-- V3 已应用不可改；角色授权按权限 code 关联，不依赖固定角色 ID。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO permission (code, name, resource, action, scope)
VALUES
    ('sponsor:manage:any', '维护赞助商（创建/编辑/删除/排序/上传 Logo/管理列表）；sponsors 分区准入', 'sponsor', 'manage', 'any')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    resource = VALUES(resource),
    action = VALUES(action),
    scope = VALUES(scope);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'sponsor:manage:any'
WHERE r.team_id = @team_id AND r.code = 'ADMIN';
