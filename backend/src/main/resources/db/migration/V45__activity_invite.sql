-- 活动邀请（P-250）：复用 invite_link 承载活动分享的过期链接。
ALTER TABLE invite_link
  MODIFY COLUMN type TINYINT UNSIGNED NOT NULL COMMENT '0-入队;1-比赛;2-活动',
  ADD COLUMN activity_id BIGINT UNSIGNED NULL COMMENT '活动邀请关联活动ID' AFTER match_id,
  ADD KEY idx_invite_activity (activity_id);
