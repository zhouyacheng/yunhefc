-- P-229：固定小组出勤率分母改为窗口内已结束且未取消的全部球队比赛（去除建档日裁剪）。
-- V28 已应用不可改；此处仅同步 fixed_group_member.attendance_total 列注释，表结构不变。

ALTER TABLE fixed_group_member
  MODIFY COLUMN attendance_total INT UNSIGNED NOT NULL DEFAULT 0
  COMMENT '窗口已结束且未取消的球队比赛总数(不按球员建档日裁剪)';
