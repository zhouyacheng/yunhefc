-- 季度固定小组（M20，P-191）：2 个权限码与角色授权，权限码总数 41 -> 43。
-- V3 已应用不可改；角色授权按权限 code 关联，不依赖固定角色 ID。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO permission (code, name, resource, action, scope)
VALUES
    ('fixedgroup:view:any', '浏览当前季度固定小组公示、B 端周期读取与组对历史', 'fixedgroup', 'view', 'any'),
    ('fixedgroup:manage:any', '生成/重生成、草稿调整、公示、等额互换；fixedgroups 分区准入', 'fixedgroup', 'manage', 'any')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    resource = VALUES(resource),
    action = VALUES(action),
    scope = VALUES(scope);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'fixedgroup:view:any'
WHERE r.team_id = @team_id AND r.code IN ('ADMIN', 'PLAYER');

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'fixedgroup:manage:any'
WHERE r.team_id = @team_id AND r.code = 'ADMIN';
