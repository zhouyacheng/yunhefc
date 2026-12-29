---
name: database-rules
description: MySQL 表结构、命名、枚举、伪删除、索引、约束与 Flyway 迁移规范
---

# 数据库设计规范

## 1 目的与适用范围

本规范约束 yunhefc 的 MySQL 8.4 表结构、字段、索引、约束与 Flyway 迁移，适用于 `scripts/sql/schema.sql`、`scripts/sql/quartz.sql` 及后续所有迁移脚本。

设计依据：`docs/design/03.整体架构设计.md`、`docs/design/04.数据库设计.md`、`docs/design/05.API接口设计.md`。

一句话总纲：**命名稳定、枚举有编码、字段有注释、业务表无物理外键、永不使用 CHECK、迁移可重复、查询走索引**。

---

## 2 命名与类型

1. 数据库对象统一小写 `snake_case`；表名使用单数，例如 `team`、`player`、`team_match`。
2. 避开 MySQL 保留字；已用 `team_match`、`app_user`、`app_role`、`match_grouping`。
3. 主键统一 `id BIGINT UNSIGNED AUTO_INCREMENT`；关联字段使用 `{实体}_id`，例如 `team_id`、`player_id`、`match_id`。
4. 关联表使用复合主键，例如 `user_role(user_id, role_id)`、`role_permission(role_id, permission_id)`。例外：`content_post_like` 按 04 §5.36 采用自增 `id` + `uk_content_post_like(post_id, user_id)`，与业务表统一自增主键一致，并支持取消点赞后恢复同一行；`vote_selection` 仿该先例按 04 §5.39 采用自增 `id` + `uk_vote_selection(vote_id, option_id, user_id)`，改票整批替换恢复同一行、不留改票史。
5. 字段类型准确表达业务含义：
   - 时间：`DATETIME(3)`，统一 Asia/Shanghai（+08:00）墙钟。
   - 布尔：`TINYINT(1)` 或 `TINYINT UNSIGNED`，0/1，`COMMENT` 写明含义；`is_deleted`、`is_captain` 等标志列沿用 `TINYINT UNSIGNED`。
   - 枚举：`TINYINT UNSIGNED`，`COMMENT` 写数字映射。
   - 标识/哈希：哈希用 `CHAR` + `ascii_bin`（如 `token_hash`、`request_hash`）；可变长度标识用 `VARCHAR` + `ascii_bin`（如 `mp_openid`）。
   - 结构化数据：`JSON`，例如前后快照、事件载荷。
   - 金额：`DECIMAL(10,2)`，存正数、方向表达收支（`team_ledger_entry`）。
6. 不使用逗号、分号拼接多值；多值使用 JSON 或关联表。
7. 字符集统一 `utf8mb4`，排序规则 `utf8mb4_0900_ai_ci`；大小写敏感字段显式 `ascii_bin`。

---

## 3 主键、关联与完整性

1. 每张表必须有主键；主键唯一、非空、稳定标识记录。
2. 业务上必须唯一的值使用唯一约束，不依赖应用层判重。
3. 业务表之间使用逻辑关联字段，由应用服务维护关联完整性；**业务表不创建物理外键**。
4. Quartz 官方 11 张表的 5 个框架外键是唯一例外，保持官方结构，不删除、不扩散到业务表。
5. 多球队预留：按球队隔离的聚合根带 `team_id`；查询的 `teamId` 来自登录上下文，不信任客户端传入。
6. **永不使用数据库 CHECK**；状态/类型枚举、范围与跨字段规则全部由应用层强校验，完整清单见 `04.数据库设计.md` §8.1。至少覆盖：
   - 换人事件字段完整性、进球助攻/点球约束；
   - 外挂不得候补；
   - 时间、容量、赛季、分组分数、坐标范围；
   - 预置/自定义阵型归属、报名容量上限。
7. 唯一性、非空与默认值仍由数据库保证；业务规则不得依赖数据库异常，应用层必须返回明确业务错误码。
8. 约束命名统一 `uk_`、`idx_` 前缀；本项目永久禁用 `CHECK`/`chk_`，不提供例外，也不要创建此类约束。

---

## 4 枚举、COMMENT 与伪删除

1. 每张业务表必须有表级中文 `COMMENT`；所有字段必须带中文 `COMMENT`；枚举/布尔字段的 COMMENT 同时写明数字与含义。
2. 枚举编码以 `04.数据库设计.md` §2.4 为唯一事实源；API 返回 code + `*Label`，请求只接受数字 code。
3. 48 张业务表（含 P-142 内容 4 张，已由 V20 与 `schema.sql` 同步；P-175 投票批 3 张 `vote`/`vote_option`/`vote_selection` 已由 V22 与 `schema.sql` 同步；P-187 赞助批 1 张 `sponsor` 已由 V25 同步；P-191 固定小组批 5 张已由 V28 同步；P-224 公共消息 1 张 `message` 已随 V37 同步；P-244 相互配合统计快照 1 张 `cooperation_stats` 已随 V44 同步）均包含：

```sql
is_deleted TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '0-未删除;1-伪删除'
```

4. 查询默认过滤 `is_deleted=0`；伪删除不物理删除，也不自动释放唯一约束。
5. `registration.active` 为 `TINYINT UNSIGNED` 严格 0/1（1-有效；0-无效）；`active_unique` 为生成列（有效=1；无效=NULL），由唯一键 `UNIQUE(match_id, player_id, active_unique)` 保证“仅一条有效报名”，同时允许多条取消/移除历史。
6. 事件删除同时写 `is_deleted=1` 与 `deleted_at/deleted_by`；查询同时过滤两者。
7. 账号、比赛、报名等业务生命周期仍用状态字段表达；`is_deleted` 只表示伪删除，不替代业务状态。

---

## 5 索引

1. 高频查询、分页排序、逻辑关联字段建立索引；索引以实际查询与执行计划为依据。
2. 列表分页优先使用 `(过滤列, 排序列)` 组合索引，并带稳定 tie-breaker。
3. 唯一约束由唯一索引实现；不要为同一列重复建普通索引。
4. 业务表当前 100 条 KEY/UNIQUE 定义（P-74 V13 新增 `uk_user_mp_openid`；V14 排行榜仅加列不建索引；V16 活动与账本新增 12 条后为 72；V18 新增 `idx_activity_image_activity` 后为 73；V15（待批准）删除旧 `openid` 后为 79；P-142 内容 4 表新增 7 条后为 80；P-175 投票批 3 表新增 5 条后为 85；P-187 赞助 1 表新增 `idx_sponsor_team_tier_sort` 后为 86；P-191 固定小组 5 表新增 8 条后为 94；P-224 公共消息 1 表新增 2 条后为 96；P-244 相互配合统计快照 1 表新增 `uk_cooperation_stats_team` 后为 99；P-250 V45 邀请新增 `idx_invite_activity` 后为 100）；复核未发现完全重复或前缀可覆盖项，不重复建可覆盖索引（P-66 新增 `idx_audit_team_operated`）。
5. `is_deleted` 作为通用过滤条件，不单独建低选择性索引；查询在现有索引前缀后附加 `is_deleted=0`。
6. Quartz 官方索引随框架保留，不做业务索引收敛。
7. 索引变更通过 Flyway 迁移；不在生产环境手工 `CREATE INDEX`。

---

## 6 审计、时间与保留

1. 时间统一 `DATETIME(3)` 存 Asia/Shanghai（+08:00）墙钟；业务边界（报名截止/锁定默认按 `system_setting` 键 `match.deadlineTimes` 取开赛前一天时刻，默认 20:00/20:01，单场可覆盖；签到窗口比赛当天 00:00–23:59、缺勤 +6h）直接在 Asia/Shanghai 推导后存储。应用连接池通过 Hikari `data-source-properties.connectionTimeZone=Asia/Shanghai` 与 `connection-init-sql` 固定驱动和会话时区，禁止依赖容器默认时区；`DEFAULT CURRENT_TIMESTAMP(3)` / `ON UPDATE CURRENT_TIMESTAMP(3)` 必须与驱动时区同标尺。接口层输出 ISO-8601 `+08:00` 偏移。
2. 业务主表包含 `created_at`；可变表包含 `updated_at`；关联表、子表与事件去重表可使用业务时间字段替代（如 `registered_at`、`recorded_at`、`used_at`、`processed_at`）；关键写操作记录 `created_by/updated_by` 等操作人字段。
3. 事件修改历史写 `event_history`；审计日志不删除，年度导出 OSS 冷备。
4. 保留策略：
   - 通知按 `created_at` 满 90 天物理删除；
   - Outbox SENT 按 `sent_at`、FAILED 按 `created_at` 均满 7 天物理删除，PENDING 不清理；
   - 失效邀请满 30 天物理删除：`status=2` 且 `expires_at` 过期，或 `status=1` 且 `revoked_at` 早于 `now-30d`；先删 `invite_use` 再删 `invite_link`；
   - `consumed_event` 按 `processed_at` 满 7 天；`idempotency_key` 按 `expires_at`；
   - 事件历史永久保留。
5. 账号、球员、比赛、报名、考勤、事件不做物理删除；使用状态、`is_deleted` 或 `deleted_at`。

---

## 7 Flyway 迁移

1. 所有 DDL 通过 Flyway 迁移，随应用启动执行；禁止手工改表。
2. 基线顺序：
   - `V1__baseline_schema.sql`：27 张业务表（基线；V16 后共 31 张，V18 后共 32 张，V20 后共 36 张，V22 后共 39 张，V25 后共 40 张，V28 后共 45 张，V37 后共 46 张，V40 后共 47 张，V44 后共 48 张）；
   - `V2__quartz_schema.sql`：11 张 Quartz 表；
   - `V3__seed_team_roles_permissions_settings.sql`：球队、角色、28 权限、9 项配置（V10 删除其中 6 项分组权重）；
   - `V4__seed_formation_templates.sql`：8 套阵型、64 个槽位；
   - `V5__add_table_comments.sql`：27 张业务表的表级中文注释；
   - `V6__backfill_cancel_lock_match_day_0100.sql`：取消锁定回填（P-51）；
   - `V7__reset_session_and_align_seed_timezone.sql`：Flyway 会话重置与新库种子时区回填（P-65）；
   - `V8__add_audit_log_operated_at.sql`：审计操作时间列、历史回填与索引（P-66）；
   - `V9__player_skill_decimal.sql`：球员星级与分组手动分改为两位小数（P-68）。
   - `V10__remove_grouping_weight_settings.sql`：伪删除分组权重配置并更新分组分数列注释（P-72）。
   - `V11__wechat_registration.sql`：历史迁移，`app_user.phone` 曾改为可空。
   - `V12__restore_user_phone_not_null.sql`：清理无手机号账号及相关数据，恢复 `app_user.phone NOT NULL`。
   - `V13__add_user_mp_openid.sql`：新增 `app_user.mp_openid` 与 `uk_user_mp_openid`；旧 `openid` 保留只读（P-74）。
   - `V14__leaderboard_stats.sql`：`player_stats_summary` 新增 `internal_appearances`、`internal_wins`、`own_goals`，仅加列不建索引（P-84）。
   - `V15`：保持空号，等待 `openid` 清理单独批准。
   - `V16__team_activity_ledger.sql`：新增 `team_activity`、`activity_signup`、`ledger_category`、`team_ledger_entry` 四表与索引，并补 `notification.type` 列注释 12/13（P-92、P-99）。
   - `V17__seed_activity_ledger.sql`：新增 5 个活动/账本权限码与角色授权，写入 7 个内置账本分类（P-92）。
   - `V18__activity_family_and_images.sql`：`team_activity` 新增 `family_allowed`；新增 `activity_image`；回填存量单图后删除 `location_image_key`（P-105/P-106/P-107）。
   - `V19__activity_capacity_required.sql`：`team_activity.capacity` 存量 NULL 回填 50，改为 `NOT NULL DEFAULT 50`（P-121）。
   - `V20__content_album_post.sql`（P-142）：新增 `content_album`、`content_album_photo`、`content_post`、`content_post_like` 四表与 7 条索引，并补 `notification.type` 列注释 14-内容举报。
   - `V21__seed_content_permissions.sql`（P-142）：新增 4 个内容权限码与角色授权（ADMIN 全授、PLAYER 授 `content:view:any`/`content:create:own`、GUEST 不授）。
   - `V22__vote.sql`（P-175，已实施）：新增 `vote`、`vote_option`、`vote_selection` 三表与 5 条索引，并补 `notification.type` 列注释 15-投票发布/16-投票取消；DDL 与 04 §5.37–§5.39 逐字一致（见 06 §199）。已于 2026-11-29 在生产执行。
   - `V23__seed_vote_permissions.sql`（P-175，已实施）：新增 3 个投票权限码与角色授权（ADMIN 全授、PLAYER 授 `vote:view:any`、GUEST 不授）。已于 2026-11-29 在生产执行。
   - `V24__player_positions.sql`（P-186，已实施）：`player` 新增 `secondary_position`、`third_position` 可空列并更新 `position` 注释为第一位置；按旧 `secondary_positions` JSON 首个合法元素回填第二位置后删除旧列。表数 39、索引 85 不变。已于 2026-12-06 在生产执行。
   - `V25__sponsor.sql`（P-187，已实施）：新增 `sponsor` 表与 1 条索引（表 39→40、索引 85→86），DDL 与 04 §5.40 逐字一致；`schema.sql` 已同步。已于 2026-12-06 在生产执行。
   - `V26__seed_sponsor_permissions.sql`（P-187，已实施）：新增 `sponsor:manage:any` 与 ADMIN 授权（PLAYER/GUEST 不授）。已于 2026-12-06 在生产执行。
  - `V27__grouping_strategy.sql`（P-188，已实施）：`match_grouping` 新增 `strategy TINYINT UNSIGNED NOT NULL DEFAULT 0`（0-按球员星级均衡/1-按位置均衡），历史行按 0 回填；表 40、索引 86 不变。迁移文件与 `schema.sql` 已创建，本地 dev 已迁移至 V27，已于 2026-12-06 在生产执行。
   - `V28__fixed_group.sql`（P-191，已实施）：新增 `fixed_group_cycle`、`fixed_group`、`fixed_group_member`、`fixed_group_swap`、`match_grouping_fixed_group` 五表与 8 条索引（表 40→45、索引 86→94）；`match_grouping.strategy` 注释扩为 0/1/2，`notification.type` 注释补 17-固定小组公示；DDL 与 04 §5.41–§5.45 逐字一致，`schema.sql` 已同步。已于 2026-12-07 在生产执行。
   - `V29__seed_fixedgroup_permissions.sql`（P-191，已实施）：新增 `fixedgroup:view:any`、`fixedgroup:manage:any` 与角色授权（ADMIN 全授、PLAYER 授 `view`、GUEST 不授）。已于 2026-12-07 在生产执行。
   - `V30__grant_player_event_permissions.sql`（P-194，已实施）：不新增权限码，补授 PLAYER 角色 `event:edit:any`、`event:delete:any`（正式球员事件修改/删除与管理员同权）；表 45、索引 94、权限码 43 均不变；本地 dev 已于 2026-12-07 执行，生产已于 2026-12-07 执行。
   - `V31__align_fixedgroup_permission_name.sql`（P-195，已实施）：仅把 `fixedgroup:view:any` 的权限名称改为「浏览季度固定小组公示、B 端周期读取与组对历史」，与 FGR-01 返回最新已公示周期的口径一致；表 45、索引 94、权限码 43 均不变；已于 2026-12-07 在生产执行。
   - `V32__grant_guest_view_permissions.sql`（P-196，已实施）：不新增权限码，补授 GUEST 角色 `attendance:view:any`、`lineup:view:any`、`grouping:view:any`（外挂可在 C 端只读查看全队报名/考勤、阵容与分组）；GUEST 仍不具备后台准入；表 45、索引 94、权限码 43 均不变；已于 2026-12-08 在生产执行。
  - `V33__player_remark.sql`（P-197，已实施）：`player` 新增 `remark VARCHAR(200) NULL` 备注列（位于 `region` 之后）；表 45、索引 94、权限码 43 均不变；本地 dev 与生产均已于 2026-12-08 执行。
  - `V34__seed_job_permissions.sql`（P-209，已实施）：新增权限码 `job:manage:any` 并授予 ADMIN（PLAYER/GUEST 不授）；无 DDL，表 45、索引 94 不变，权限码 43→44；已于 2026-12-09 在生产执行。
  - `V35__seed_dashboard_permissions.sql`（P-210，已实施）：新增权限码 `dashboard:view:any` 并授予 ADMIN、PLAYER（GUEST 不授），用于 C19/MP21 球队看板与 DBD-01；无 DDL，表 45、索引 94 不变，权限码 44→45，接口 170→171，需求 197→203。
  - `V36__backfill_match_deadline_prev_day_2000.sql`（P-214，已实施）：存量比赛截止/锁定回填——仅未伪删除、未开赛且状态为报名中/报名截止/锁定的比赛，按开赛前一天 20:00/20:01 重算 `signup_deadline`/`cancel_lock`；已延期/已取消/进行中/已结束保持原值；无 DDL，表 45、索引 94、权限码 45 不变；已于 2026-12-12 在生产执行。
  - `V37__message.sql`（P-224，已实施）：新增 `message` 表与 2 条索引（表 45→46、索引 94→96），DDL 与 04 §5.46 逐字一致，`schema.sql` 已同步；本地 dev 已于 2026-12-14 执行。
  - `V38__seed_message_permissions.sql`（P-224，已实施）：新增权限码 `message:manage:any` 并授予 ADMIN（PLAYER/GUEST 不授）；无 DDL，权限码 45→46，`role_permission` 70→71；本地 dev 已于 2026-12-14 执行。
  - `V39__update_fixed_group_attendance_total_comment.sql`（P-229，已实施）：仅更新 `fixed_group_member.attendance_total` 列注释（窗口已结束且未取消的球队比赛总数(不按球员建档日裁剪)），类型/默认/非空不变；表 46、索引 96、权限码 46 不变；V28 历史迁移不改；已于 2026-12-15 在生产执行。
  - `V40__player_stats_import.sql`（已实施）：新增 `player_stats_import` 排行榜导入基线表与 2 条索引；STA-03 读取本队全部未删除导入行（不限定 source），管理端 B19 经 STA-04~07 维护；表 47、索引 98，权限码 46 不变。
  - `V41__seed_stats_import_permissions.sql`（已实施）：新增权限码 `stats:manage:any` 并授予 ADMIN（PLAYER/GUEST 不授）；无 DDL，权限码 46→47，`role_permission` 71→72，表 47、索引 98 不变；对应 B19 历史排行榜数据管理（STA-04~07）。
  - `V42__clear_disabled_mp_openid.sql`（P-233，已实施）：仅数据回填，清空 `app_user.status=2` 且 `mp_openid IS NOT NULL` 的账号微信绑定（`UPDATE app_user SET mp_openid=NULL WHERE status=2 AND mp_openid IS NOT NULL`）；无 DDL，表 47、索引 98、权限码 47 不变；本地/测试库已验证，生产已于 2026-12-21 随 V44 同步执行。
  - `V43__player_stats_import_created_by.sql`（P-241，已实施）：`player_stats_import` 在 `imported_at` 后新增可空 `created_by BIGINT UNSIGNED NULL COMMENT '创建人用户ID;存量数据为空'`；存量行保持 NULL（管理端显示「—」），STA-05 新增/同键复活时写入当前管理员，STA-06 不修改创建人；表 47、索引 98、权限码 47 不变；本地 dev 已于 2026-12-20 执行，生产已于 2026-12-21 随 V44 同步执行。
  - `V44__cooperation_stats.sql`（P-244，已实施）：新增 `cooperation_stats` 表与 `uk_cooperation_stats_team` 唯一索引（表 47→48、索引 98→99），每队一行 JSON 快照，由 `cooperationStatsJob` 每 5 分钟重算并刷新 Redis 10 分钟缓存；权限码 47、接口 187、需求 217 不变；本地 dev 与生产均已于 2026-12-21 执行。
  - `V45__activity_invite.sql`（P-250，本地 dev 与生产均已于 2026-12-24 执行）：`invite_link` 新增 `activity_id BIGINT UNSIGNED NULL COMMENT '活动邀请关联活动ID'` 与 `idx_invite_activity (activity_id)`，`type` 注释扩为 `0-入队;1-比赛;2-活动`（表 48、索引 99→100）；`schema.sql` 已同步；权限码 47、接口 191→192、需求 221→222。
  - `V46__grouping_captain.sql`（P-252，本地 dev 与生产均已于 2026-12-27 执行）：`match_grouping_player` 在 `team` 后新增 `is_captain TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '是否队长;0-否;1-是'`（表 48、索引 100、权限码 47、接口 192 不变，需求 224→225）；`schema.sql` 已同步。
  - `V47__grant_player_lineup_permissions.sql`（P-269，已实施）：不新增权限码，补授 PLAYER 角色 `lineup:edit:any`（正式球员可编辑阵容与阵型模板）；无 DDL，表 48、索引 100、权限码 47、接口 193 不变；本地 dev 与生产均已于 2026-12-29 执行。
3. 迁移保持小步、向后兼容；采用 expand/contract：先加兼容字段，再切读写，最后清理旧字段。单部署单元不存在新旧版本并行的滚动窗口时，允许在同一迁移完成加列/建表/回填/删列，但必须在 04 §9 记录该例外（如 V18）。
4. 不做逆向迁移；回滚优先回滚代码，不兼容变更人工修复或从手工 `mysqldump` 恢复（生产无自动备份、无 PITR，P-168）。
5. 启动健康检查覆盖迁移结果；迁移失败阻断启动。
6. 迁移脚本不得包含 `DROP DATABASE`、`USE`、生产凭证或环境相关硬编码。
   - **例外（P-168 一次性 cutover）**：生产 RDS→Compose 的 RUNBOOK §1.1.1/一次性向导允许 `DROP DATABASE`/`CREATE DATABASE` 重建空库，以及 Quartz `qrtz_*→QRTZ_*` 重命名；schema 仍由 Flyway 管理，导入保留 `flyway_schema_history`。见 06 §192。

---

## 8 查询与写入约定

1. 禁止 `SELECT *`；显式列名，复杂查询放 XML。
2. 使用 `#{}` 绑定参数；动态排序字段走白名单，禁止 `${}` 拼接。
3. 避免 N+1；批量查询/写入使用批量 upsert/foreach。
4. 唯一约束冲突转换为明确业务错误码，不把 SQL 异常抛给前端。
5. 乐观锁使用 `version` 条件更新；更新行数为 0 视为版本冲突。
6. 事务默认只修改一个聚合；四个例外：报名生命周期、注册建档（含注销后重新入队复活，P-233）、账号生命周期编排（含注销与恢复 P-233、转外挂 P-258）、比赛/活动删除编排（P-182）；INV-02 复用审核/转正编排。
7. 跨模块查询通过 read port，不直接访问对方表。
8. 所有写入前必须调用领域校验服务；批量导入、测试数据与 Quartz 任务复用同一校验，不得绕过。数据库只兜底 `NOT NULL`、默认值与唯一键。

---

## 9 常见坑

- ❌ 业务表建物理外键，导致迁移、清理、分库分表受限。
- ❌ 枚举继续用 VARCHAR，或只改 TINYINT 不写 COMMENT。
- ❌ 新增字段不写 COMMENT，或 COMMENT 不写数字映射。
- ❌ 使用数据库 CHECK/`chk_` 约束；本项目永久禁用，业务规则只能由应用层强校验。
- ❌ 依赖数据库约束异常做业务校验，或批量导入绕过应用层校验。
- ❌ 新增业务表漏加 `is_deleted`，查询不过滤伪删除。
- ❌ 认为伪删除会释放唯一键，删除后直接复用手机号/球衣号/编号。
- ❌ `active` 用 0/1 但没有 `active_unique`，多次取消触发唯一冲突。
- ❌ 事件只写 `deleted_at` 不写 `is_deleted`，或查询只过滤其中一个。
- ❌ 为 `is_deleted` 单独建低选择性索引，或重复建已有索引前缀。
- ❌ 手工改生产表；Flyway 迁移不可重复或依赖环境。
- ❌ 使用 `SELECT *`、`${}` 拼接、循环单条查询。
- ❌ 会话、驱动与存储时区不一致（必须同为 Asia/Shanghai），或 `DATETIME` 不带毫秒精度。

---

## 10 审查清单

- [ ] 表名/字段 snake_case、单数、避开保留字
- [ ] 主键/关联字段类型与命名正确，关联表使用复合主键
- [ ] 枚举字段为 TINYINT UNSIGNED，COMMENT 含数字映射
- [ ] 48 张业务表有表级中文 COMMENT；所有字段有中文 COMMENT
- [ ] 48 张业务表均有 `is_deleted`，查询默认过滤
- [ ] `registration.active` 0/1，`active_unique` 参与唯一键
- [ ] 业务表 0 物理外键；Quartz 5 框架外键保留
- [ ] 数据库无 CHECK（永久禁用）；应用层校验清单（04 §8.1）已实现并被测试覆盖
- [ ] 索引覆盖查询，无重复/可覆盖索引；`is_deleted` 不单独建索引
- [ ] 时间存 Asia/Shanghai 墙钟、`DATETIME(3)`；业务边界直接在 Asia/Shanghai 推导
- [ ] 唯一约束、`version` 乐观锁、批量写入正确
- [ ] Flyway V1–V47 顺序正确、可重复、无环境硬编码（V15 为空号；V22/V23 随投票批实施票 02 创建，已于 2026-11-29 在生产执行；V24 随 P-186 创建，已于 2026-12-06 在生产执行；V25/V26 随 P-187 赞助批实施票创建，已于 2026-12-06 在生产执行；V27 随 P-188 创建，已于 2026-12-06 在生产执行；V28/V29 随 P-191 实施票 02 创建，V30 随 P-194 创建，V31 随 P-195 创建，均已于 2026-12-07 在生产执行；V32 随 P-196 创建，已于 2026-12-08 在生产执行；V33 随 P-197 创建，已于 2026-12-08 在生产执行；V37/V38 随 P-224 创建，已于 2026-12-14 在本地 dev 执行；V39 随 P-229 创建，仅更新列注释，已于 2026-12-15 在生产执行；V40 为排行榜旧系统导入基线表；V41 为历史排行榜数据管理权限种子（无 DDL）；V42 随 P-233 创建，仅清空存量已注销账号 mp_openid（无 DDL，生产已于 2026-12-21 随 V44 同步执行）；V43 随 P-241 创建，仅给 player_stats_import 加可空 created_by 列，本地 dev 已执行，生产已于 2026-12-21 随 V44 同步执行；V44 随 P-244 创建，新增 cooperation_stats 统计快照表，本地 dev 与生产均已于 2026-12-21 执行；V45 随 P-250 创建，invite_link 新增 activity_id 与 idx_invite_activity，本地 dev 与生产均已于 2026-12-24 执行；V46 随 P-252 创建，match_grouping_player 新增 is_captain 列，本地 dev 与生产均已于 2026-12-27 执行；V47 随 P-269 创建，补授 PLAYER 角色 lineup:edit:any，无 DDL，本地 dev 与生产均已于 2026-12-29 执行）
- [ ] 未执行生产 DDL、未手工改表
