-- 事件权限（P-194）：正式球员获得与管理员相同的事件修改/删除权限。
-- 不新增权限码；V3 已应用不可改，角色授权按权限 code 关联，不依赖固定角色 ID。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code IN ('event:edit:any', 'event:delete:any')
WHERE r.team_id = @team_id AND r.code = 'PLAYER';
