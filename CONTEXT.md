# 术语表

## CI 基础镜像

供给 e2e job 的预装运行环境镜像：Node、pnpm、Playwright Chromium、JDK、mysql client 均已固化。
版本由不可变 tag 编码（`24.04_pw<playwright>_node<node>`），与前端 lockfile 的对应关系见
[ADR 0001](docs/adr/0001-ci-base-image.md)。

## e2e job

仅在 main 运行的真实后端冒烟链路：真实 JDK 后端 + MySQL + Redis + Playwright 浏览器用例。
与 PR 三项必需检查不同，它可以失败重跑而不阻塞合并。

## 分页 Feed module

小程序 `utils/paged-feed.ts`：统一 reset/append、key 切换、generation 丢弃与 load-more 守卫的列表 module；页面只消费 state 快照。

## Web/Admin 分页 Feed module

shared `paged-feed.ts`（纯 core，内部 seam，不经 barrel）+ `use-paged-feed.ts`（`usePagedFeed` composable，对外 interface，经子路径 `@yunhefc/shared/use-paged-feed` 引用，vue 为 peerDependency）：web/admin 页码替换分页的加载 module，拥有代次丢弃、key 切换清空并自动 load、失败保留旧 items 写 error、setPage/setPageSize（改 pageSize 回第 1 页）、reload（重取当前页）、reloadFromFirst（回第 1 页强制刷新）、refreshKey（筛选 token：变更 setKey、同值回第 1 页刷新）、locate（跨页定位，作废在途）与 update（条目变换 + totalDelta）；页面消费扁平 refs + actions（refs 顶层只读，items 条目按可变 T 暴露以兼容 features 签名，数据变更一律走 update/set/reload action），URL query 同步留在页面。不含 append/loadMore、silent 刷新与非分页详情加载（详情属后续 guarded-load 兄弟 module）；保留手写并豁免代次收拢：NotificationList（append+双列表联动）、web useLedgerDetail（单 seq 守 3 路并行）、admin useMatchCatalog（onLoaded 提交时回调与 force 刷新非 feed 形状）、signups 与非分页 load()（Roles/Ledger summary）。小程序不引（ADR 0003），与「分页 Feed module」为两端独立实现，失败口径统一到小程序已验证口径（2026-11-29 评审确认）。

## 写冲突协议 module

api-client `conflict.ts`（barrel 导出）：写冲突的域→码集注册表 + `writeConflict(caught, domain)` 纯分类器（`{kind: version|state|refresh, code, currentVersion?}`——code 供同 kind 多码分支免再判 caught；currentVersion 仅 40901 payload 有数字时提取）+ `resolveWriteConflict(caught, domain, refresh)` 分类并恰好一次 await 注入的刷新。域集：match（40901/40902/40903/40905）、activity（40901/40916/40917/40918，40919 报名忙不入）、vote（40901/40921，与小程序防御集对齐）、event/lineup（40901/40905）、grouping（40905/40911）、ledger（40901）。UX 意图（关对话框 / 重取权威版本回填 / inline+手动刷新）与文案、version 取数协议（写前 fetchAuthoritative vs 列表行快照）均留页面。语义例外不入域集：LED-10 分类保存的 40901（名称重复复用码）、40915 结果未知重试编排。小程序 `utils/api-errors.ts` 的三个谓词为本地移植，不引本 module（ADR 0003），口径以注册表为准。

## Content feed module

小程序 `utils/content-feed.ts`：动态/相册/照片列表的 feed module，建立在「分页 Feed module」之上，拥有 content 列表的 pageSize、跨页定位（通知定位 5 页 ×100）与条目更新；页面只消费 state 快照，不持有 cursor、total 或分页守卫。

## guarded-load module

小程序 `utils/guarded-load.ts`：页面加载与生命周期的单一 module，`createGuardedLoads(setData)` 返回一份按 key 共享代次的登记表。页面持有方式为单一约定：`loadRegistry: GuardedLoads | null` 页面字段 + 懒建 `guardedLoads()` 访问器（跨页面实例隔离，卸载随实例回收；10 个消费页统一此写法，不再有 module `let loads`）。`run`（loading/error 复位、迟到响应丢弃、失败空态回退、`begin` 静默刷新保形、`ready` 请求前置门禁 + 取代即中止、`fail` 定制失败补丁、`then` 成功后延迟合并）负责主加载；`boot`/`refresh` 收拢门禁四连（pending→sessionReady→resolve→after，首帧未就绪时 refresh no-op）；`every`/`show`/`hide` 管 30 秒倒计时周期（onShow 重启、onHide 暂停、dispose 永久停）；`manage` 登记 feed，`invalidate(key)` 只作废单键（主加载 reload 保留无关在途 loader），`dispose` 统一作废在途、停周期并释放 feed（onUnload 只调一次，杜绝漏 dispose）。页面只提供 fetcher、映射与回退字段。`paged-feed.ts` 已内聚「保内容时刷新失败按错误文案变化 toast 一次」的去重（票 08）；所有 feed 消费页（votes/profile/posts/album-detail/content-feed 与 schedule/activity/ledger）的 onChange 不再各自去重，只做 setData（本页派生聚合如 ledger 的 `groups` 另计）。受 ADR 0003 约束保持小程序本地实现，不经共享包；`match-detail` 分享封面走登记表单键 `key: 'cover'`（主加载 `load()` 只 `invalidate` 四个 loader 键，封面跨 reload 保留，onUnload `dispose` 才作废）；`match-detail` 主加载本身仍保留页内手写 `this.data.seq`（多段并行提交，非 run 形状）。

## 跨页 invalidation module

小程序 `utils/invalidation.ts`：写入方用 `invalidate('my-registrations')` 声明命名资源已失效，订阅方用 `subscribe(...).consume()` 在刷新时机消费一次即复位；资源名是接口的一部分，不再暴露隐藏布尔。

## ImageStore

`infra/storage` 的图片上传 module：接收 `MultipartFile`、`ImagePolicy(prefix, maxBytes, tooLargeMessage)` 与 owner 用户 ID，implementation 内完成读取、体积校验、格式嗅探、对象键 `{prefix}/{ownerUserId}/{ULID}.{ext}`、OSS 写入与 15 分钟签名 URL。键布局只在此一处定义，写入口经 `ImageStore.issuedTo`（是否签发给该 owner）/ `issuedUnder` 判定，各域不再持反向正则。callers（头像、活动图片、相册照片、投票选项图）只声明 policy 与后续领域动作；删除时机同样收在 module：落库失败补偿走 `StoredImage.discard()` → `ObjectRemoval.remove`（立即），记录删除路径走 `ObjectRemoval.deleteAfterCommit`（存在活动事务时推迟到提交后），均为 best-effort 失败只记 WARN。

## 写操作 outcome

小程序写操作只接收领域输入，返回 `WriteOutcome`（patch/toast/error/reload/refreshEventId）；setData、忙闲标记、确认弹窗时机与弹层开关由页面负责。报名/取消已收拢到 `utils/registration-writes.ts`，首页、我的、比赛详情三页共用，取消确认弹窗文案由该 module 的 `confirmCancel` 单源；签到、状态修改与事件录入/删除在 `pages/match-detail/actions.ts`，复用同一协议类型。我的页取消不重取比赛详情：行视图 `canCancel` 作入口门禁，时间窗漂移由服务端 REG-02 校验与冲突重载兜底。

## 排行榜

`stats` 读模型提供的 7 项球员榜单：出场、进球、助攻、场均进球、场均助攻、胜率、乌龙；只收录正式且 ACTIVE 球员，公开可见，复用 1 分钟汇总。

## 生涯累计

当前赛季 + 历史累计，即不晚于当前 Asia/Shanghai 自然年的赛季汇总；排行榜 `scope=all` 使用该窗口。各计数按赛季求和，场均 = 总进球（助攻）/总出场，胜率 = 总胜场/总队内赛出场。

## 历史累计（固定列）

排行榜单赛季窗口（`scope=season`）的固定列：只汇总早于当前 Asia/Shanghai 自然年的赛季，不含当前赛季与未来赛季；不随所选赛季或榜单切换变化；`scope=all` 时隐藏并返回 `history=null`。

## 累计固定列

排行榜单赛季窗口同时展示「历史累计（不含当前赛季）」与「生涯累计（含当前赛季）」两组固定数据；三组都只展示当前榜单主指标（如出场榜只显示出场数）；生涯累计 = 当前赛季 + 历史累计；`scope=all` 时两组均隐藏并返回 `career=null`、`history=null`。

## 出场（统计出场 / 列表场次数）

所选赛季比赛已结束（`team_match.status=4`，取消比赛不计）且本人报名为 CONFIRMED 的场次数。球队页 C04/MP05、球员个人比赛数据 C18/MP20 的「出场」为 PLR-01 `matchCount` / PLR-10 列表长度（实时读取）；STA-01 与排行榜的 `appearances` 由 `stats` 汇总任务按同一口径计算，允许 1 分钟延迟。P-215 起两处口径一致，不再按考勤（正常/临时到场）统计；临时到场与缺勤不影响统计出场。

## 比赛报名补录

管理员在 B02 比赛名单抽屉为本队正式且账号 ACTIVE 的球员补录报名（REG-08，P-228）：比赛状态 0/1/2（报名中/报名截止/锁定）可补录，不受报名截止时间限制；按正式池名额判定，未满确认、满进候补、候补满拒绝；外挂、待审核与注销账号不可补录；已确认/候补重复拒绝，已取消/已移除可重新补录；不发站内通知、写审计 `REGISTRATION_ADD`。

## 注销后重新入队（P-233）

同一手机号允许注销后再次入队并保留历史：AUTH-03 注册（自助/邀请/比赛邀请）、AUTH-21 小程序绑定手机号、PLR-11 管理员手动添加与新增 PLR-12 B07「恢复」均可命中 `DISABLED` 账号并复活原 `app_user` 与 `player`；历史因主键不变保留，但注销时取消的报名/活动报名与通知已读状态不恢复。复活清空全部旧角色（含 ADMIN 与自定义）并按本次身份授予默认角色（正式 PLAYER / 外挂 GUEST）；档案按本次入队输入重置（未提供字段清空、星级 3.00、头像清空；B07 恢复对话框预填旧档案可改）；注销时清空 `mp_openid`（存量由无 DDL 数据回填 V42 清空），复活后需重新绑定微信；注册类复活额外写 `ACCOUNT_REACTIVATE` 审计、B07 恢复写 `USER_RESTORE` 审计，均不发通知；未复活前登录/短信重置/旧微信仍 40104，前端提示「账号已注销，可通过手机号重新注册入队」。

## 球员个人比赛数据

球队页球员卡下钻的公开只读逐场列表（C18/MP20）：只列本人 CONFIRMED 报名且已结束的比赛，展示日期与赛季场次、双方与有效比分、进球、助攻，不展示上场时间；赛季跟随球队页并可切换；进球只算 GOAL、乌龙与软删除事件不计，助攻只算 GOAL 的助攻者。由 `query` 读模型经 PLR-10 跨域组合，不落表、不复用 1 分钟统计汇总。

## 分组策略

队内分组生成时选择的规则：`0-STAR_BALANCED`（按球员星级均衡，默认，行为不变）、`1-POSITION_BALANCED`（按位置均衡）与 `2-FIXED_GROUPS`（按固定小组，消费当季已公示的季度固定小组）。位置均衡以第一位置分桶，第二/第三位置可用于补位（每名球员只计一个位置），局部搜索位置差优先于总分差；警告仍按第一位置统计。按固定小组由管理员为两队各选 1–4 个固定组（两侧不重叠），缺席从机动池按位置自动补位。策略随分组落库 `match_grouping.strategy`（缺省 0），手动调整保持原策略，切换策略须重新生成；B06/C03/MP04 展示。

## 季度固定小组

**季度固定小组**：
按自然季度把在册正式球员分为最多 8 个四人固定组与一个公共机动池的编制；每季度重新统计与洗牌，公示后当季锁定。
_Avoid_: 分级分组、梯队分组

**固定组**：
季度固定小组中的一个四人组，组号为一组…八组；跨比赛保持成员稳定。
_Avoid_: 核心组、主力组

**机动池**：
未进入固定组的正式球员集合，无固定队友；固定组成员缺席时按位置与较少被补入者优先补位。
_Avoid_: 替补席、候补池

**等额互换**：
公示后固定组梯队内两个不同固定组的各一名球员，经双方同意、由管理员代录的互换；只交换所属组，不改组号、人数与机动池。
_Avoid_: 转会、调组

**公示**：
管理员确认季度分组后对正式球员与管理员公开的状态；公示即锁定，不可重新生成或增删成员。
_Avoid_: 发布、上线

## 队内赛胜率

只统计队内赛（`team_match.type=1`）、按已保存分组判定一方的个人胜率：分母为该球员 CONFIRMED 报名、已分组、已结束未取消且比分已知的场次（不要求考勤到场），平局计分母不算胜；训练赛、对外比赛与未分组场次不计。

## 标准竞赛排名

同值同名次、下一名跳号的排名方式（1、1、3）；并列用原始分数判定，同值内按次级指标 → 号码升序排列。

## 派生状态装配

小程序 `utils/match-detail-state.ts`：`deriveMatchDetailState` 把比赛详情、本人报名、考勤、会话（登录/待审核/权限/用户/球员类型）与注入时钟 `now`（纯函数不读时钟）派生为 MP04 页面 patch——报名/取消决策、签到窗口与提示、邀请与内容入口、事件录入门禁、报名状态文案与色调；页面 `syncWindowState()` 只应用结果，不在 `load()` 重算窗口派生。`createEventEditGate` 单份装配逐事件可编辑门禁，事件行渲染与编辑入口共用。

## 队内活动

`activity` 域组织的聚餐/年会等非比赛活动：独立实体，不复用比赛；状态为报名中 → 报名截止 → 已结束（报名中可直接结束），另有已取消；已结束与已取消均可恢复为报名中/报名截止（P-110/P-114），重新组织也可走「复制活动」新建（复用创建接口预填，不复制报名）；任意状态均可编辑字段，编辑不改变状态；满员后拒绝报名而不设候补；人数上限必填、默认 50，不提供无上限；活动可设置是否允许携带家属，开启后家属与家属备注由报名人填写，人数上限只计报名人数、不含家属；场地环境图片最多 10 张、每张不超过 5 MiB；报名人数是派生值；管理员可为本队正式且账号 ACTIVE 的球员补录报名（ACT-15，仅报名中/报名截止、受人数上限约束、不受报名截止时间限制，P-218）；详情公开可读，报名队列经 ACT-05 单独加载、仅正式球员与管理员可见。

## 最近活动

队内活动列表的 `scope=latest`：在类型/状态筛选后限定 `status=报名中`（不论是否已过截止或满员），按 `start_at` 降序分页，与其他 scope 一样支持排序；「历史」为 `start_at` 早于当前时间，「全部」不限。

## 账本条目

`ledger` 域的一笔球队收支：金额存正数、方向表达收支；分类是独立实体（内置 7 个，管理员可自定义与停用，只停用不删除），流水方向须与分类方向一致；可挂球员与活动但不自动摊分；余额 = 收入 − 支出，不设期初余额。

## 动态与相册

**动态**：队内时间线上的一条帖子：作者、正文、媒体；可引用 0 或 1 个相册，也可以是没有相册的纯文字帖子。
_Avoid_: 帖子、朋友圈、feed、内容

**相册**：可被多名正式球员上传照片的集合，可挂 0 或 1 个比赛/活动（同一比赛允许多个相册），无归属即为球队通用相册；只含照片，不含视频。
_Avoid_: 图集、相片库、影集

**动态媒体**：动态的图片完全由所引用的相册承载，不单独建帖子图片表；纯文字即不引用相册。

**相册归属**：相册的比赛与活动字段至多一个非空，两者皆空为球队通用相册；相册不存独立活动时间，列表按创建时间排序。

## 投票

`vote` 域的队内民意征集，仅管理员可创建：标题、描述、2–10 个选项（每选项至多 1 图，与活动图同口径）；`maxChoices` 统一单多选语义（1 = 单选，N = 最多选 N 项，不提供"不限"）；独立实体，不挂比赛/活动。仅登录的正式球员与管理员可见可投；投票实名、分级可见——普通投票人只见各选项票数与自己的选择，管理员可见全量明细；票数与已投/应投实时展示，应投为当前正式球员数、纯展示不设法定人数，并列由管理员人工裁定。生命周期为进行中 → 已结束/已取消：截止即终态不可重开（重投走新建，到达截止由定时任务自动置已结束），取消只读留痕；进行中可改截止时间，截止前可改票与撤票，改票整批替换且不留改票历史；文字修正（标题/描述/选项文字，修错别字）仅限进行中，选项不可增删、选项图发布后完全只读（不可换、不可增、不可删）——改结构 = 取消后新建；只伪删除。创建与取消触发站内消息，不做截止提醒。
_Avoid_: 表决、问卷、poll

## 赞助商

`sponsor` 域的公开致谢条目：名称与 Logo 必填，简介可选（非空即展示）；等级固定为白金赞助、黄金赞助、特别支持三级，按等级分组、组内手动排序；独立实体，不挂比赛/活动；仅管理员维护（创建/编辑/删除/排序/换 Logo），C 端与小程序赞助墙公开只读；纯展示，无外链、无详情页；仅伪删除，删除即下架。
_Avoid_: 合作伙伴、广告位、赞助广告

## 球队看板

`query` 跨域只读组合包承载的运营聚合页（C19/MP21）：人员统计（当前在册正式队员与外挂人数，均仅计未删除且账号 ACTIVE 的球员档案）、位置分布（在册正式球员第一位置）、赛季进球/助攻（读统计汇总表，按赛季升序、当前赛季补 0）、月度进球/助攻（读事件表，按比赛开赛时间归属最近 12 个自然月、当前在册正式球员）、每场报名人数（近 12 场已结束比赛的 CONFIRMED 正式/外挂）、地区分布（原值分组，空值归「未填写」）与最近 12 个月的账本收支；DBD-01 数据部分（含 `members`）缓存 10 分钟，图表显隐实时读取。仅持 `dashboard:view:any` 的正式球员与管理员可见，纯只读、不新增业务表；接口为页面级只读聚合例外 `DBD-01`，账本数据经 `contracts.ledger` 只读端口读取。B09 可逐项显示/隐藏人员统计与 6 张图表共 7 项（`charts.members` 等），配置存 `system_setting` 键 `dashboard.chartVisibility`，经 `contracts.settings` 只读端口读取；显隐只影响卡片展示，不改变统计口径；空态仍按 6 张图表判断（仅人员统计开启时保留人员统计卡与空态，7 项全关仅空态，P-211/P-223/P-259/P-260）。
_Avoid_: 数据大屏、运营后台、BI、报表中心

## 首页功能菜单

C01（Web 用户端）与 MP06（小程序）首页的快捷入口（活动、账本、动态、赞助、投票、看板、排行榜、相互配合、固定小组、分组规则）。各入口默认展示，由 B09 系统设置的 10 个开关统一控制显隐，配置存 `system_setting` 键 `home.menuVisibility`，经 C 端公开只读接口 SET-03 `GET /c/home/menus` 下发；配置缺失或非法按展示处理。隐藏仅影响首页入口展示，不改变页面直达与接口权限；开关与原有可见性/权限门禁叠加。小程序不提供投票入口，`votes` 开关仅影响 Web（P-232/P-253）。
_Avoid_: 导航栏、底部菜单、快捷导航

## 分组规则

C21（Web `/grouping-rules`）与 MP23（小程序 `pages/grouping-rules/index`）的公开只读静态说明页：展示队内分组三种策略——按球员星级均衡（默认）、按位置均衡、按固定小组——的概览、要点与四步流程；文案与管理端 B06「规则说明」弹窗单源（`GROUPING_STRATEGY_RULES`，小程序镜像同值）。入口在 C01/MP06 首页「更多」区固定小组下方，受 B09 `groupingRules` 开关控制（P-253）。
_Avoid_: 分组算法文档、策略百科

## 公共消息

消息中心发布的队内公告：由管理员创建、编辑、发布与下架，生命周期为草稿 → 已发布 → 已下架；C 端与小程序首页顶部公告条向已登录用户展示「已发布」消息，多条轮播，不弹窗、不记录已读；公告条可关闭，关闭仅本次会话生效、不落本地，下次进入重新展示。与站内通知（`notification`）是两个独立概念，公共消息不按用户逐条投递。
_Avoid_: 站内通知、通知中心、公告管理

## 相互配合

`query` 跨域只读组合包承载的公开只读统计页（C20/MP22）：汇总全部未取消且已结束比赛（全部赛季与类型）中 GOAL 且助攻人非空的助攻事件，输出相互配合矩阵（行「从」= 助攻者、列「到」= 进球者，每块最多 11×11 分块，行列带「总计」）与相互配合前 10 名球员（ECharts 横向堆叠条形图 + 明细表）。仅正式球员（含已离队/已注销档案），矩阵单元格与前 10 只计正式×正式；外挂不进矩阵，但正式助攻外挂计入该球员行总计、外挂助攻正式计入该球员列总计、总计格含全部合格事件，存在外挂参与事件时页面提示条说明。入口在 C01/MP06 首页「更多」区排行榜下方、固定小组上方，受 B09 `cooperation` 开关控制；免登录、无权限码；数据由 `cooperationStatsJob` 每 5 分钟写入 `cooperation_stats` 快照并刷新 Redis 10 分钟缓存，快照缺失时实时聚合兜底并回填。
_Avoid_: 传切配合、连线图、助攻网络

## 正式转外挂（P-258）

管理员在 B07 对 ACTIVE 正式球员经 `PLR-13`（`POST /b/players/{id}/demote`，`player:edit:any`，请求 `{reason}` + Idempotency-Key）把正式球员转为外挂：移除 `PLAYER`、授予 `GUEST` 并保留自定义角色；目标持有 `ADMIN` 时拒绝（须先在 B08 移除管理员角色）；已是外挂幂等返回，非 ACTIVE 正式球员 `42201`。球衣号与档案字段保留，`player.type=0` 后生成列 `formal_jersey` 自动为 NULL 释放正式号码唯一约束；不改写既有报名（`registration.type` 为报名时快照）、考勤、事件、阵容、分组等历史数据，转外挂后的新报名按外挂池且不可候补。写 `PLAYER_DEMOTE` 审计（含原因）并通知本人 `ROLE_CHANGED`；与账号生命周期编排共用同一事务例外（不涉及 Registration），不发其他通知。
_Avoid_: 降级球员、撤销正式身份、开除
