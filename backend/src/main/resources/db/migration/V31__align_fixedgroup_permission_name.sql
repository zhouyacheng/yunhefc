-- P-195：FGR-01 返回最新已公示周期（不限当前自然季度），权限文案不再限定「当前季度」。
-- V29 已应用不可改；此处仅对齐权限名称，权限码与角色授权不变。

UPDATE permission
SET name = '浏览季度固定小组公示、B 端周期读取与组对历史'
WHERE code = 'fixedgroup:view:any';
