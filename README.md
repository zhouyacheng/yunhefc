<p align="center">
  <img src="logo.png" width="140" alt="云河FC 队徽" />
</p>

<h1 align="center">云河FC</h1>

<p align="center">单支业余足球队的运营工具与对外展示窗口</p>

云河FC 面向 8 人制业余球队，覆盖建赛、报名、候补、签到、事件比分、阵容分组，以及排行榜、队内活动、球队账本、动态与相册、投票、赞助、季度固定小组、球队看板与公共消息等日常运营。项目提供三个客户端，共用同一套后端 API：

- **C 端 Web**：访客查看赛程、球队、排行榜与赞助；登录球员报名，并查看活动、账本、动态、投票、固定小组与球队看板
- **B 端管理后台**：管理员维护比赛、球员、报名考勤、事件、阵容分组、角色权限、活动、账本、投票、赞助、固定小组、看板配置、公共消息、定时任务、历史排行榜导入、通知与审计
- **微信小程序**：与 C 端同口径的核心球员体验，支持微信登录、比赛邀请与活动分享卡片、球队看板分包

## 项目状态

- 需求与设计已冻结：需求文档 v2.18；设计文档 01 v0.78 / 02 v1.97 / 03 v1.77 / 04 v0.86 / 05 v1.30 / 06 v3.76，M01–M22 已评审
- 能力已实现：MVP 与后续批次全部落地——账号权限、球员档案、比赛、报名候补、考勤、事件比分、阵容分组、通知、审计、系统配置、排行榜、队内活动、球队账本、动态与相册、投票、赞助、季度固定小组、球队看板、公共消息、历史排行榜导入
- 数据契约：47 张业务表（另有 11 张 Quartz 表）、98 条业务索引、185 个 API、47 个权限码、215 个需求 ID，Flyway 迁移至 V41（V42 数据回填计划项）

## 功能

| 领域 | 能力 |
|---|---|
| 账号与权限 | 手机号 + 密码登录、微信小程序登录、短信绑定手机号、待审核/正常/注销状态、RBAC 自定义角色、C → B 一次性票据免登录交接、Redis 会话（C 端 7 天 / B 端 12 小时）、登录与短信限流 |
| 球员与球队 | 球员档案（第一/第二/第三位置、星级、球衣号、公开备注）、管理端手动新建球员、赛季统计、球队页、球员个人比赛数据页、7 项排行榜与生涯/历史累计固定列、管理端历史排行榜导入基线 |
| 比赛运营 | 比赛创建与状态机、自动/手动状态控制、每周一自动创建周六队内赛、报名截止与锁定规则、延期/取消/恢复、删除级联清理、比赛邀请与小程序分享卡片 |
| 报名与考勤 | 报名、候补与递补、名额控制与并发防超卖、管理员补录报名、签到（比赛当天 00:00–23:59）、名单与考勤、一键签到、缺勤处理 |
| 事件与比分 | 事件录入、按权限编辑与删除、计分事件推导比分、比分兜底、事件时间线 |
| 阵容与分组 | 阵型模板、阵容拖拽与版本冲突、队内分组（按星级均衡 / 按位置均衡 / 按固定小组）、季度固定小组（草稿、调整、公示、等额互换、机动池补位） |
| 通知与审计 | 业务通知、已读与 90 天物理清理、操作日志查询与年度导出、Outbox + 进程内事件分发 |
| 队内活动 | 独立活动实体、状态流转与恢复、报名队列、家属报名、管理员补录、活动图片、分享封面 |
| 球队账本 | 收支流水、内置与自定义分类、明细/统计双视图、按日小计与周期趋势 |
| 动态与相册 | 时间线动态、相册照片、点赞、举报、照片压缩上传、OSS 签名读与缩略图 |
| 投票 | 管理员发起、2–10 个选项（每项至多 1 图）、单多选统一 `maxChoices`、实名分级可见、截止即终态、改票/撤票 |
| 赞助 | 白金赞助 / 黄金赞助 / 特别支持三级、按级分组排序、公开赞助墙、管理员维护 |
| 球队看板 | 位置/地区分布、赛季与月度进球助攻、每场报名人数、月度账本收支、6 张图表逐张显隐 |
| 公共消息 | 公告草稿/已发布/已下架、首页公告条轮播（仅登录可见、无已读、可关闭） |
| 系统与运维 | 系统设置、内置定时任务（查看/编辑 cron/启用停用）、自动建赛开关、消息中心 |

## 技术栈

| 层 | 选型 |
|---|---|
| 后端 | Java 21、Spring Boot 3.5.16、Spring Security、MyBatis-Plus 3.5.14、Flyway |
| 数据 | MySQL 8.4（唯一事实源，Compose 自建）、Redis 6.2.24（会话/缓存/限流/锁） |
| 异步与调度 | Outbox + 进程内有界线程池事件分发（不使用 Kafka）；Quartz JDBC 定时任务 |
| 前端 | Vue 3、Vite、TypeScript、Pinia、Vue Router；C 端 Vant 4，B 端 Element Plus 2；ECharts |
| 小程序 | 微信原生小程序 + Vant Weapp（看板分包按需引入 ECharts） |
| 存储 | 阿里云 OSS（私有 Bucket + 签名 URL；头像/活动/相册/赞助为按自然月轮换的长期签名与缩略图，其余 15 分钟） |
| 部署 | Docker Compose + Nginx，单 ECS；GitHub Actions 构建与发布 |

## 系统结构

```mermaid
flowchart LR
  C["C 端 Web<br/>Vue 3 + Vant"] --> N["Nginx"]
  B["B 端 Admin<br/>Vue 3 + Element Plus"] --> N
  M["微信小程序"] --> N
  N --> API["Spring Boot 3.5<br/>模块化单体"]
  API --> DB[("MySQL 8.4")]
  API --> R[("Redis")]
  API --> OSS["阿里云 OSS"]
```

后端按业务领域分包（`common`、`contracts`、`infra`、`query`、`stats`、`auth`、`player`、`match`、`registration`、`attendance`、`event`、`lineup`、`grouping`、`activity`、`ledger`、`content`、`vote`、`sponsor`、`fixedgroup`、`message`、`notification`、`audit`、`settings`），模块间通过应用服务、只读端口或领域事件协作；跨域只读聚合由 `query` 组合包承载。

## 目录结构

```text
backend/                 Spring Boot 单部署单元
frontend/
  apps/web/              C 端 Web（Vue 3 + Vant）
  apps/admin/            B 端管理后台（Vue 3 + Element Plus）
  apps/miniprogram/      微信小程序（原生 + Vant Weapp）
  packages/              api-client、permissions、shared
  e2e/                   Playwright 端到端用例
docs/
  design/                01–06 设计文档
  rules/                 数据库/API/异步消息/日志/Java 规则
  adr/                   架构决策记录
  fixedgroup/            季度固定小组需求与技术文档
scripts/
  sql/                   业务 DDL、Quartz DDL、测试数据
  dev-backend.sh         本地后端启动脚本（MySQL 3307 / Redis 6380）
  migration/             数据迁移脚本
prototype/               静态可交互原型
deploy/                  Docker Compose、Nginx、Dockerfile、RUNBOOK
```

## 快速开始

### 前置环境

- JDK 21（后端编译与测试必须使用 21）
- Node 24、pnpm 12（`frontend/package.json` 已固定）
- Docker（集成测试通过 Testcontainers 启动 MySQL 8.4 / Redis 6.2.24）
- 本地 MySQL 与 Redis，供后端 dev profile 使用

### 后端

本机推荐使用 `scripts/dev-backend.sh`：按本机 Docker 端口（MySQL 3307、Redis 6380）启动，并从 `~/.zshrc` 读取微信小程序与 OSS 凭证。

```bash
./scripts/dev-backend.sh
```

没有微信与 OSS 凭证时，用 mock 模式手动启动：

```bash
cd backend
SPRING_PROFILES_ACTIVE=dev OSS_MODE=mock WECHAT_MINI_MODE=mock \
  DB_URL='jdbc:mysql://localhost:3306/yunhefc?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=utf8' \
  REDIS_PORT=6379 \
  ./mvnw spring-boot:run
```

默认端口 `8080`；更多环境变量见 [`backend/README.md`](backend/README.md)。

### Web 前端

```bash
cd frontend
pnpm install
pnpm dev:web      # http://localhost:5273
pnpm dev:admin    # http://localhost:5274/admin/
```

Vite 把 `/api` 代理到 `http://localhost:8080`。

### 微信小程序

```bash
cd frontend
pnpm install
pnpm --filter @yunhefc/miniprogram prepare:vant
```

用微信开发者工具导入 `frontend/apps/miniprogram` 并填写 AppID。本地联调把 `utils/config.ts` 改为 `'local'`，并在「详情 → 本地设置」勾选「不校验合法域名」。不要使用开发者工具的「构建 npm」，统一执行 `prepare:vant`（看板 ECharts 产物由 `prepare:echarts` 生成并已提交）。

### 测试数据

```bash
mysql -uyunhefc -pyunhefc yunhefc < scripts/sql/test-data.sql
```

测试账号 `1001` / `1002`，密码 `Passw0rd!`。

### 静态原型

```bash
python3 -m http.server 4173 --directory prototype
```

访问 `http://localhost:4173/index.html`。原型仅用于演示交互与信息架构，不是生产代码。

## 验证

```bash
# 后端
cd backend && ./mvnw test && ./mvnw verify

# 前端
cd frontend
pnpm -r build
pnpm -r typecheck
pnpm -r test
pnpm lint
pnpm format:check

# 小程序
pnpm --filter @yunhefc/miniprogram typecheck
pnpm --filter @yunhefc/miniprogram test
```

Playwright 端到端测试依赖已启动的后端与种子数据：

```bash
cd frontend
pnpm exec playwright install chromium
pnpm test:e2e
```

CI（`.github/workflows/ci.yml`）在 PR 上运行原型 JS 语法检查、后端 `mvnw verify`、前端 typecheck / build / test；`main` 额外运行真实后端 + MySQL + Redis 的 Playwright E2E 并构建镜像。

## 部署

生产为单 ECS + Docker Compose（MySQL 8.4 / Redis / backend / Nginx），应用镜像由 CI 构建并推送 ACR。发布由 `.github/workflows/deploy.yml` 手动触发，只接受属于 `origin/main` 的提交。完整步骤、回滚与排障见 [`deploy/RUNBOOK.md`](deploy/RUNBOOK.md)；生产密钥只放服务器 `.env`，不入库、不进 Git。

## 文档

| 内容 | 位置 |
|---|---|
| 需求与验收口径 | [`docs/云河FC-需求文档.md`](docs/云河FC-需求文档.md) |
| 功能模块 | [`docs/design/01.功能模块梳理.md`](docs/design/01.功能模块梳理.md) |
| 页面与交互 | [`docs/design/02.页面结构与交互设计.md`](docs/design/02.页面结构与交互设计.md) |
| 整体架构 | [`docs/design/03.整体架构设计.md`](docs/design/03.整体架构设计.md) |
| 数据库设计 | [`docs/design/04.数据库设计.md`](docs/design/04.数据库设计.md) |
| API 与权限 | [`docs/design/05.API接口设计.md`](docs/design/05.API接口设计.md) |
| 评审结论与决策 | [`docs/design/06.设计方案评审结果.md`](docs/design/06.设计方案评审结果.md) |
| 编码与数据规则 | [`docs/rules/`](docs/rules) |
| 架构决策记录 | [`docs/adr/`](docs/adr) |
| 领域术语 | [`CONTEXT.md`](CONTEXT.md) |
| 季度固定小组设计 | [`docs/fixedgroup/`](docs/fixedgroup) |
| 可交互原型 | [`prototype/README.md`](prototype/README.md) |
| 前端开发说明 | [`frontend/README.md`](frontend/README.md) |
| 后端开发说明 | [`backend/README.md`](backend/README.md) |
| 部署与运维 | [`deploy/RUNBOOK.md`](deploy/RUNBOOK.md) |

## 开发约定

- 需求、数据库、API、页面任一变更，必须同步所有受影响文档与原型；冲突时以需求文档与 `docs/design/06` 已确认决策为准。
- 数据库不使用 `CHECK` 约束与物理外键；枚举、范围与跨字段规则由应用层强校验。
- API 统一 `/api/v1/{c|b}/**`，成功 `code=0`；枚举响应返回数字字段与 `fieldLabel`；高风险写接口带 `Idempotency-Key`。
- 会话与权限由后端判定，前端权限码只用于导航与渲染。
- 未明确要求不提交 git；`main` / `prod` 分支禁止提交与推送。
