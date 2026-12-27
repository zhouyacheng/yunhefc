# 云河FC 项目协作规范

## 0. 当前阶段

- **进度与待走查项**：见 `docs/status/current.md`（开始任务、确认当前批次、发版/走查前必读）。
- **历史记录**：追溯某特性的历史设计冻结、评审结论或代码状态时读 `docs/status/archive.md`。
- **原型定位**：`prototype/` 仅演示交互与信息架构，不是生产代码；正式实现以设计文档为准。

## 1. 唯一事实源

改动前先读对应文档；文档冲突时，以需求文档 + 06 已确认决策为准。

| 内容 | 事实源 |
|---|---|
| 需求、MVP 边界、验收 | `docs/云河FC-需求文档.md` |
| 模块职责、依赖 | `docs/design/01.功能模块梳理.md` |
| 页面、交互、状态矩阵 | `docs/design/02.页面结构与交互设计.md` |
| 架构、技术栈、分包 | `docs/design/03.整体架构设计.md` |
| 表结构、枚举编码、索引 | `docs/design/04.数据库设计.md` |
| API 契约、权限、错误码 | `docs/design/05.API接口设计.md` |
| 评审结论、P-01~P-25 | `docs/design/06.设计方案评审结果.md` |
| 数据库/API/异步消息/日志/Java 规则 | `docs/rules/*.md` |
| 业务 DDL / Quartz DDL | `scripts/sql/schema.sql`、`scripts/sql/quartz.sql` |
| 可交互原型 | `prototype/`（`prototype/README.md`） |

**同步规则**：需求/DB/API/页面任一变更，必须同步所有受影响文档与原型；DB 同步 04 + `schema.sql`，API 同步 05 + 04，页面同步 02 + `prototype/`，决策记录写入 06。

## 2. 项目硬约束

- **单队 MVP**：8 人制业余球队；不引入多队、平台超管、微服务、K8s、二期功能。
- **技术栈固定**：Java 21、Spring Boot 3.5.x、MyBatis-Plus、Flyway、MySQL 8.4、Redis 6.2.24、Quartz JDBC、进程内有界线程池事件分发（P-167，不用 Kafka）、Vue 3 + Vite + TypeScript、C 端 Vant、B 端 Element Plus、Docker Compose + Nginx。
- **文件存储**：统一使用阿里云 OSS；开发、测试、生产同一 OSS，私有 Bucket + 签名 URL。
- **数据库约定**：
  - 枚举字段 `TINYINT UNSIGNED`，`COMMENT` 写数字与枚举映射；48 张业务表（含 P-142 内容 4 张已随 V20、P-175 投票 3 张已随 V22、P-187 赞助 1 张已随 V25、P-191 固定小组 5 张已随 V28、P-224 公共消息 1 张已随 V37、P-244 相互配合统计快照 1 张已随 V44 同步）带表级中文 `COMMENT`，所有字段带中文 `COMMENT`。
  - 全部业务表均有 `is_deleted`（0-未删除；1-伪删除）；查询默认过滤 `is_deleted=0`。
  - `registration.active` 为 0/1（1-有效；0-无效）；`active_unique` 承担唯一键。
  - 业务表 0 物理外键；Quartz 11 表、5 个框架外键为官方例外。
  - **永不使用 `CHECK`**：数据库永久禁用任何 `CHECK`/`chk_` 约束；枚举、范围与跨字段规则全部由应用层强校验（04 §8.1）。
  - 伪删除不释放唯一键；现有 100 条业务索引保留（P-74 V13 新增 `uk_user_mp_openid`，P-92 V16 新增 12 条，V18 新增 `idx_activity_image_activity`，V15 删除旧 `openid` 唯一键后为 79；V20 内容 4 表新增 7 条后为 80；V22 投票 3 表新增 5 条后为 85；P-187 赞助 1 表新增 `idx_sponsor_team_tier_sort` 后为 86；P-191 固定小组 5 表新增 8 条后为 94；P-224 公共消息 1 表新增 2 条后为 96，V37 已实施；P-244 相互配合统计快照 1 表新增 `uk_cooperation_stats_team` 后为 99，V44 已实施；P-250 V45 新增 `idx_invite_activity` 后为 100，本地 dev 与生产均已于 2026-12-24 执行），不重复建可覆盖索引。
- **API 约定**：
  - 路径 `/api/v1/c/**`（C 端）、`/api/v1/b/**`（B 端）；统一 envelope，成功 `code=0`。
  - HTTP 状态码表达类别；body 返回 `code/message/data/requestId`。
  - 列表统一 `Page<T>`；小型只读集合按 05 §2.2 例外。
  - 枚举响应返回数字 `field` + `fieldLabel`；请求只接受数字 code，Label 只读。
  - 高风险写接口带 `Idempotency-Key`；阵容/状态/事件等用 `version` 乐观锁。
  - 权限码统一 `资源:动作:范围`；ADMIN 拥有全部权限；PENDING 只走状态白名单。
- **模块边界**：controller → application → domain → infrastructure；跨模块通过应用服务、read port 或领域事件；事务例外仅报名生命周期（管理员移除报名含同事务软删除本场考勤，P-240；已结束比赛另清理该球员本场事件/阵容/分组，P-254）、注册建档、账号生命周期编排、比赛/活动删除编排四处。

## 3. 工作流

1. **读事实源**：按改动类型读取对应文档与 `docs/rules/*`。
2. **列影响面**：需求？01/02/03/04/05/06？`schema.sql`？`prototype/`？
3. **先确认再改**：遇到歧义、关键业务规则、DB/API 契约变更，一次只问一个关键问题；给出候选、建议与影响，等回答后继续。
4. **文档优先**：先改设计文档，再同步 SQL/API/原型；未经明确要求不写业务代码、不执行 SQL。
5. **验证后汇报**：跑下方验证清单，汇报改动文件、验证结果、待确认项；阶段或进度变化时更新 `docs/status/current.md`，不在 `CLAUDE.md` 追加进度日志。

**完成标准**：所有受影响文档已同步；验证清单全部通过；汇报中明确未执行项。

## 4. 目录与代码位置

```
docs/design/       01–06 设计文档
docs/rules/        database/api/messaging/logging/java 规则
scripts/sql/       schema.sql、quartz.sql、test-data.sql
prototype/         静态可交互原型
backend/           Spring Boot 单部署单元
frontend/          pnpm workspace
frontend/apps/web/     C 端 Vue 3 + Vant
frontend/apps/admin/   B 端 Vue 3 + Element Plus
frontend/apps/miniprogram/ 微信小程序（原生 + Vant Weapp）
frontend/packages/     共享 API、权限与类型
deploy/            Docker Compose、Nginx、Dockerfile、RUNBOOK
```

- 后端分包按 03 §4：`common`、`contracts`、`infra`、`query`、`stats`、`auth`、`player`、`match`、`registration`、`attendance`、`event`、`lineup`、`grouping`、`content`、`vote`（票 02 基座已建）、`sponsor`（已实施）、`fixedgroup`（基座、统计排名与分组生成/公示状态机已实施）、`notification`、`audit`、`settings`（`activity`、`ledger` 已实施；`content` 基座、相册域与动态域已实施；`vote` 基座与投票域 VOT-01~12（票 03）已实施；`sponsor` 域与 SPA-01~07 已实施；`fixedgroup` 基座（V28/V29、实体、权限、通知 17 与 Quartz T8）、统计排名与分组生成/公示状态机已实施，FGR 接口与比赛接入待票 05–09）。
- 修改 Java/DB/API/异步消息/日志前，必须分别阅读 `docs/rules/java-rules.md`、`database-rules.md`、`api-rules.md`、`messaging-rules.md`、`logging-rules.md`。

## 5. 编码规范（精简）

### Java

- 命名：类 `UpperCamelCase`；方法/变量 `lowerCamelCase`；常量 `UPPER_SNAKE_CASE`。
- 参数做格式、范围、业务校验；业务异常带明确错误码。
- MyBatis-Plus 优先；复杂查询写 XML/自定义 SQL；`#{}` 绑定，动态排序走白名单。
- 避免 N+1；批量查询/写入；统一异常处理；不向前端泄露 SQL、堆栈、密钥。
- 领域规则放 domain/application，不放 Controller 或 SQL。

### Vue

- Composition API + `<script setup>`；C 端 Vant，B 端 Element Plus。
- 页面结构、交互、状态以 02 与原型为准；API 统一封装，不在页面重复写请求。
- 处理加载中、失败、空数据；前端路由守卫只做导航，权限由后端校验。
- 不在前端代码暴露密钥、服务端凭证。

### 通用

- 注释只写业务意图、复杂逻辑、关键设计原因；保持简洁。
- 未经明确要求不提交 git；提交前先确认分支与变更范围。
- 提交信息、PR 描述与代码注释中不得出现任何 Claude 署名行，包括 `Co-Authored-By: Claude`、`🤖 Generated with [Claude Code]` 及其他 AI 署名。
- 不允许切换到main/prod分支, main/prod分支不允许提交和推送, 在main/prod分支时先进行提示

## 6. 验证清单

- `grep -c '^CREATE TABLE' scripts/sql/schema.sql` = 48；业务索引 = 100；业务外键 = 0；`CHECK` = 0。
- `quartz.sql` = 11 表、5 框架外键。
- 基础设施术语收口：`grep -rn 'RDS PITR\|阿里云 RDS\|yunhefc_migrator\|yunhefc_app' docs/ deploy/ scripts/ CLAUDE.md` 仅允许出现在 cutover、历史记录或「已被 P-168 取代」注记中。
- 受版本控制文件不含明文口令：`DB_PASSWORD`/`MYSQL_ROOT_PASSWORD` 只写服务器 `.env`（600），示例一律用 `__CHANGE_ME__` 或占位符。
- 05 = 192 接口、47 权限码；需求 = 225 ID（123 MVP + 1 二期 + 1 不做（NOTIFY-04，P-173）+ 10 排行榜批次 + 23 活动与账本批次 + 12 内容批次 + 12 投票批次 + 10 赞助批次 + 11 固定小组批次 + 2 球员个人比赛数据批次 + 8 球队看板批次 + 6 消息中心批次 + 2 相互配合批次 + 1 分享封面 + 1 自动建赛模板 + 1 活动分享有效期 + 1 分配队长）。
- Markdown 表格列数检查通过；16 个原型 JS `node --check` 通过；Playwright 冒烟无 console error。
- DB 改动：04 与 `schema.sql` 逐表核对字段/类型/默认/约束/表注释/字段注释。
- 后端建立后：`mvn test` 通过；空库 Flyway 迁移幂等；接口契约与 05 一致。
- 未执行 SQL、未实现 API、未写业务代码时，在汇报中明确说明。

## 7. 先确认的红线

以下操作先向用户确认，即使处于自动接受模式：

- 删除文件、目录或 git 历史。
- 修改 `.env`、密钥、token、证书、CI/CD 配置。
- `git push`、`git rebase`、`git reset --hard`、强制推送。
- 生产部署、公开发布、执行 SQL 脚本。
- 修改已确认的需求、技术栈或 DB/API 契约。
- 新增需求文档未定义的功能或模块。

## Agent skills

### 问题跟踪

Issue 与规格说明以本地 Markdown 形式存放在 `.scratch/<feature>/`。详见 `docs/agents/issue-tracker.md`。

### 分诊标签

五个规范角色，标签字符串与角色名相同（`needs-triage`、`needs-info`、`ready-for-agent`、`ready-for-human`、`wontfix`）。详见 `docs/agents/triage-labels.md`。

### 领域文档

单上下文：仓库根目录的 `CONTEXT.md` 加上 `docs/adr/`。详见 `docs/agents/domain.md`。
