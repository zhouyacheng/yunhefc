-- 注销即解除微信小程序绑定（P-233）：清空存量已注销（status=2）账号的 mp_openid。
-- 待审核/正常账号的绑定保持不变；无 DDL，表 47/索引 98/权限码 47 不变。
UPDATE app_user
SET mp_openid = NULL
WHERE status = 2
  AND mp_openid IS NOT NULL;
