-- 阵容编辑权限（P-269）：正式球员获得编辑阵容与阵型模板权限。
-- 不新增权限码；V3 已应用不可改，角色授权按权限 code 关联，不依赖固定角色 ID。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code IN ('lineup:edit:any')
WHERE r.team_id = @team_id AND r.code = 'PLAYER';
