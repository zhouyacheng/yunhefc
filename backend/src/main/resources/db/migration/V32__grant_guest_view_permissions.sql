-- 外挂球员查看权限（P-196）：GUEST 可在 C 端查看全队报名/考勤、阵容与分组（只读）。
-- 不新增权限码；角色授权按权限 code 关联，不依赖固定角色 ID。
-- GUEST 仍不具备后台准入：持有这三个权限码不构成「后台权限」（见 05 §5.1）。

SET @team_id = (SELECT id FROM team WHERE name = '云河FC' LIMIT 1);

INSERT IGNORE INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code IN ('attendance:view:any', 'lineup:view:any', 'grouping:view:any')
WHERE r.team_id = @team_id AND r.code = 'GUEST';
