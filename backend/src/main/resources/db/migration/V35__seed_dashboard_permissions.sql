-- 球队看板（P-210）：新增权限码 dashboard:view:any 并授予 ADMIN、PLAYER，权限码总数 44 -> 45。
-- V3 已应用不可改；角色授权按权限 code 关联，不依赖固定角色 ID。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT INTO permission (code, name, resource, action, scope)
VALUES
    ('dashboard:view:any', '查看球队看板（位置/地区分布、月度进球/助攻、每场报名人数、月度收支）', 'dashboard', 'view', 'any')
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    resource = VALUES(resource),
    action = VALUES(action),
    scope = VALUES(scope);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'dashboard:view:any'
WHERE r.team_id = @team_id AND r.code IN ('ADMIN', 'PLAYER');
