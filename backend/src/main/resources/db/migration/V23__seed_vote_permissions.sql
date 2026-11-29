-- 投票（M18，P-175）：3 个权限码与角色授权，权限码总数 37 -> 40。
-- V3 已应用不可改；角色授权按权限 code 关联，不依赖固定角色 ID。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO permission (code, name, resource, action, scope)
VALUES
    ('vote:view:any', '浏览投票、投票/改票/撤票、B 端只读列表', 'vote', 'view', 'any'),
    ('vote:create:any', '发起投票、上传选项图、进行中修文字', 'vote', 'create', 'any'),
    ('vote:manage:any', '改截止、取消、删除、查看实名明细；votes 分区准入', 'vote', 'manage', 'any')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    resource = VALUES(resource),
    action = VALUES(action),
    scope = VALUES(scope);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code IN (
    'vote:view:any', 'vote:create:any', 'vote:manage:any'
)
WHERE r.team_id = @team_id AND r.code = 'ADMIN';

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code IN (
    'vote:view:any'
)
WHERE r.team_id = @team_id AND r.code = 'PLAYER';
