# 云河FC 微信小程序

原生小程序 + Vant Weapp。范围：微信自动登录 / 手机号+密码登录（AUTH-04）、绑定手机号、首页 / 比赛（对齐 C02 筛选与卡片）/ 比赛详情（对齐 C03：报名/取消/候补递补、签到、名单与考勤、事件录入与本人编辑、阵容/分组只读、分组卡片头部「查看分组规则」入口进入 MP23（P-276）、管理员状态修改、分享比赛邀请、头部左侧「← 回到首页」快捷入口（P-275），5:4 动态封面并在失败时回退站点静态品牌图；公开内容页支持右上角转发与分享到朋友圈，比赛/活动/邀请的转发与朋友圈封面使用后端生成的 HTTPS 封面（SHR-01/SHR-02，`ratio=5x4|1x1`），站点静态封面兜底）/ 比赛邀请落地（MP13：C07 同口径比赛信息，登录后接受 INV-02 进入比赛）/ 球队（对齐 C04：赛季、头像/地区/星级、出场/进球/助攻）/ 我的（对齐 C06：五星半星身份卡、通知、我的报名与取消、账号安全、退出登录）/ 活动（对齐 C11/C12：顶部范围分段（最近活动/已结束活动/全部，默认最近活动）+ 与比赛页一致的单「筛选」按钮与抽屉（类型/状态/月份/自定义时间）、详情报名/取消、家属与备注、分享卡片（5:4 动态封面，动态与兜底均为活动暖金强调，失败回退站点静态品牌图；公开内容页支持右上角转发与分享到朋友圈）、活动通知落点）/ 账本（对齐 C13：汇总、流水，与活动页一致的单「筛选」按钮与抽屉（方向/分类/月份/自定义时间），仅正式球员只读）/ 动态（MP14：时间线/相册双视图、发布/点赞/举报/删除、相册上传与封面管理；比赛/活动详情头部「照片」入口，无相册自动建默认相册；通知 `CONTENT_POST`/`CONTENT_PHOTO` 落点）/ 球队看板（MP21 分包：位置/地区分布、月度进球助攻、每场报名人数与月度账本收支，仅持 `dashboard:view:any` 的正式球员与管理员可见，ECharts 按需构建）。比赛列表支持类型/地点/状态/月份/自定义时间筛选、下拉刷新与上拉加载；首页 CTA 可直接报名/加入候补。首页「最近比赛」下方依次提供「活动」「账本」（仅 `ledger:view:any` 且非待审核，P-192）「动态」（P-184）「赞助」「球队看板」（仅持 `dashboard:view:any`，P-210）「排行榜」「相互配合」「固定小组」与「分组规则」入口（不展示二期能力占位，P-170），对具备后台权限的账号显示「管理后台」，复制带 AUTH-18 一次性票据的链接（60 秒有效）到浏览器打开；个人主体小程序不支持 web-view，不做内嵌。不做通用比赛分享/复制比赛链接、入队邀请、邀请管理、订阅消息、找回密码与 B 端专属操作（活动详情与比赛邀请支持微信分享卡片）。登录与绑定手机号前必须勾选《用户服务协议》（MP15）与《隐私政策》（MP16），未勾选不得手机号密码登录、微信登录、发送绑定短信或提交绑定；协议页为静态文本，「我的」页提供常驻入口。

## 结构

```text
frontend/apps/miniprogram/
├── scripts/prepare-vant.mjs     # 把 @vant/weapp 平铺到 miniprogram_npm（见下）
├── scripts/build-echarts.mjs    # 生成 MP21 分包 ec-canvas 组件与按需裁剪的 ECharts
├── tests/                       # Vitest：请求/上传封装、会话、协议同意与登录/绑定门禁、展示/CTA/筛选/详情/个人中心纯函数、分享封面、跨页失效、设计 token
└── miniprogram/
    ├── app.ts|json|wxss
    ├── styles/{tokens,controls,layout,match-card,legal}.wxss  # --yh-* 变量、跨页按钮/pill、状态布局、比赛卡片、分享封面画布、协议页
    ├── templates/{match-card,legal-page}.wxml  # 比赛卡片与 MP15/MP16 协议页共用结构
    ├── types/api.ts
    ├── utils/{config,request,api-client,session,input,notifications,datetime,presentation,paged-feed,guarded-load,invalidation,schedule-query,home-cta,home-view,match-view,match-detail-view,profile-view,idempotency,permissions,admin-entry,api-errors,registration,match-status,match-window,roster,event-form,lineup-view,grouping-view,grouping-rules,skill,team-view,activity-query,activity-view,ledger-query,ledger-view,content,content-feed,content-photo,content-entry,share,share-cover,share-cover-palette,match-invite-cover,activity-share-cover,confirm,agreement,legal}.ts
    │   ├── content-feed.ts  # content feed module：pageSize、5×100 通知定位与 update 收口
    │   ├── content.ts       # 动态/相册门禁、文案校验、列表映射与点赞状态
    │   ├── content-photo.ts # 照片长边 2048/JPEG q80 压缩与 5 MiB 校验
    │   ├── content-entry.ts # 比赛/活动头部「照片」：按归属过滤或建默认相册
    │   ├── share.ts            # 页面分享钩子与后端分享封面地址（matchShareCoverUrl/activityShareCoverUrl）
    │   ├── share-cover.ts      # 5:4 分享封面共用绘制原语（尺寸、折行、版式、背景、整卡渲染/回退/导出）
    │   ├── share-cover-palette.ts  # 比赛/活动封面色板
    │   ├── match-invite-cover.ts  # 比赛邀请 5:4 分享封面（Canvas 绘制与导出）
    │   ├── activity-share-cover.ts  # 活动分享 5:4 封面（Canvas 绘制与导出）
    │   ├── request.ts      # 传输层：Cookie jar、CSRF、ApiError
    │   └── api-client.ts   # 唯一请求入口：按域暴露函数，路径/分页/幂等键集中于此
    ├── components/
    │   ├── status-sheet/        # 管理员状态操作与延期/取消表单
    │   ├── event-form-sheet/    # 事件录入/本人编辑弹层
    │   ├── invite-sheet/        # 比赛邀请创建与分享面板
    │   └── agreement-consent/   # MP01/MP02 共用的协议勾选
    └── pages/
        ├── home/                # tab：首页（镜像 C01，真实报名）
        ├── schedule/            # tab：比赛（C02 筛选、富卡片、下拉/上拉）
        ├── team/                # tab：球队（C04 赛季、球员卡与赛季统计）
        ├── profile/             # tab：我的（通知/我的报名与取消/账号）
        ├── profile-edit/        # 编辑资料与头像
        ├── match-detail/        # 比赛详情（C03 四 Tab：概览/事件/阵容/分组）
        ├── login/               # 手机号+密码 AUTH-04 / wx.login AUTH-20
        ├── phone-bind/          # 手机号 + 短信 → AUTH-21
        ├── leaderboard/         # 排行榜（MP09：单行五列表格）
        ├── activity/            # 活动列表（MP10：顶部范围分段 + 单「筛选」按钮与抽屉）
        ├── activity-detail/     # 活动详情（MP11：报名/取消、分享、通知落点）
        ├── invite/              # 比赛邀请落地（MP13：INV-01/02，登录后进入比赛）
        ├── ledger/              # 账本（MP12：汇总与流水、单「筛选」按钮与抽屉）
        ├── posts/               # 动态（MP14：时间线/相册双视图、发布、点赞、举报、相册新建）
        ├── album-detail/        # 相册详情（上传压缩、预览、封面、照片/相册管理）
        ├── terms/               # 用户服务协议（MP15：静态文本）
        ├── privacy/             # 隐私政策（MP16：静态文本）
        ├── grouping-rules/      # 分组规则（MP23：公开只读静态说明，三策略规则）
        └── spike/               # Phase 0 会话实验页，仅用于真机验证
    └── packageDashboard/        # MP21 球队看板分包（含 ec-canvas 与按需裁剪的 ECharts）
        ├── components/ec-canvas/
        └── pages/dashboard/
```

## 会话模型（关键）

`wx.request` **不会**自动保存和回放 `Set-Cookie`。后端仍是 Cookie 会话（`YHFC_C` + `X-XSRF-TOKEN`），所以小程序端在 `utils/request.ts` 维护一个 **Cookie jar**：从响应头提取 `YHFC_C`，后续请求手动写入 `Cookie` 头。

- 会话 Cookie 写入本地存储（只存不透明会话 ID，不存密码，不记录独立有效期；服务端 7 天滑动过期兜底）；冷启动先恢复 Cookie，失败再回退 `wx.login`；退出登录或会话失效的 401 清除（登录凭证错误除外）。密码登录没有 `mp_openid`，完全依赖该持久化恢复。
- 权限码随登录、绑定与 `GET /c/me` 保存到内存 `session`，页面用 `hasPermission()` 控制报名/名单/事件/状态/阵容/分组入口；权限只是渲染依据，服务端仍强校验。
- 写请求先 `ensureCsrf()`，高风险接口带每次操作新生成的 `Idempotency-Key`；状态与事件编辑再带 `version`。
- 结论与实验记录见 `.scratch/miniprogram-login/spike.md`。
- `pages/spike` 保留用于真机复验，验证完成后可删除。

## 协议与隐私

- 登录（MP01）与绑定手机号（MP02）表单下方提供协议勾选；未勾选时手机号密码登录、微信登录、发送短信与提交绑定均被拦截。
- 同意版本记录在本地存储 `yhfc.agreement.consent`，版本值直接取 `utils/legal.ts` 的 `LEGAL_VERSION`；协议实质内容更新时只改该常量，旧同意自动失效并要求重新勾选，已恢复的会话也会被清除并回到登录。
- 协议文本在 `pages/terms/index.ts` 与 `pages/privacy/index.ts`；运营者为「上海云河FC俱乐部」、联系方式 `841603636@qq.com`，提审前须确认与小程序备案主体一致。
- 未同意当前版本时，冷启动不会静默微信登录；需在 MP01 主动登录并勾选同意。
- `app.json` 声明 `__usePrivacyCheck__: true`；`wx.chooseMedia` 等隐私接口触发授权时由微信官方隐私弹窗兜底，头像与照片仅在用户主动选择时获取。
- 小程序后台隐私保护指引：现网用「账号设置 → 服务内容声明 → 用户隐私保护指引」，提审用「管理 → 版本管理 → 提交代码审核 → 信息填写页面」；须声明手机号、选中的照片或视频信息与「读取你的剪切板」（复制后台/邀请链接）；「摄像头」不是 `chooseMedia` 的平台必填项，建议补充勾选以与隐私政策一致。

## 版本号管理（P-246）

- 当前版本：线上优先取 `wx.getAccountInfoSync().miniProgram.version`，开发/体验版为空或异常时回退 `utils/version.ts` 的 `APP_VERSION`；`package.json` 与 `APP_VERSION` 均为 `1.0.0`，每次上传发版保持与上传版本号一致。
- 启动检测：`app.ts` 在非朋友圈单页模式启动时调用 SET-04 `GET /c/app/version`（免登录）读取最低可用版本；当前版本低于最低版本时弹出不可取消的强制更新提示（`showCancel:false`），接口失败或未配置最低版本静默跳过，不阻断启动、不做非强制新版本提示。
- 最低版本配置：管理端 B09 系统设置「小程序版本 → 小程序最低版本」（`miniprogramMinVersion`，留空表示不限制）。

## 本地开发

```bash
cd frontend
pnpm install
pnpm --filter @yunhefc/miniprogram prepare:vant
```

微信开发者工具导入 `frontend/apps/miniprogram`，填写小程序 AppID。

`utils/config.ts` 默认指向生产域名；本地联调改为 `'local'`，并在 DevTools「详情 → 本地设置」勾选「不校验合法域名」。

> 不要用 DevTools 的「构建 npm」：pnpm 的符号链接布局会让它失败。统一跑 `prepare:vant`。

## 后端要求

- `WECHAT_MINI_ENABLED=true`，dev 默认 `WECHAT_MINI_MODE=real`（需配置 `WECHAT_MINI_APP_ID`/`WECHAT_MINI_APP_SECRET`；mock 的 openid 由一次性 `wx.login` code 派生，无法匹配已绑定账号）；CI/E2E 显式注入 `WECHAT_MINI_MODE=mock`（mock 客户端把 code 映射为 `mock-mp-openid-<code>`）。
- 生产 `WECHAT_MINI_MODE=real` + `WECHAT_MINI_APP_ID` / `WECHAT_MINI_APP_SECRET`。
- 小程序后台「request 合法域名」需登记 `https://www.<domain>`。

## 验证

```bash
pnpm --filter @yunhefc/miniprogram typecheck
pnpm --filter @yunhefc/miniprogram test
```

真机验收：`wx.login` → 首次绑定手机号 → 首页 CTA 报名/加入候补并刷新队列 → 比赛详情「分享比赛」（无权限不显示、创建邀请、生成 5:4 封面、分享卡片到聊天、复制链接）→ 接收方打开 MP13（匿名可看、登录后「去比赛」进入 MP04、失效 token 提示） → 管理后台入口（无权限不显示；有权限复制票据链接到浏览器兑换）→ 比赛（首屏无月份参数、筛选合并/互斥/清空、抽屉与选择层、下拉/上拉、返回不丢分页）→ 详情（头部元信息、回到首页快捷入口、报名/取消/递补、签到、名单考勤、事件录入与本人编辑、阵容/分组只读、管理员状态 0–6、冲突刷新、取消/延期横幅、404）→ 动态（经比赛/活动详情「照片」入口进入；时间线发布纯文字与引用相册动态、点赞/取消计数一致、举报、本人删除；相册新建/上传/预览/封面/删除；比赛与活动详情「照片」无相册自动建默认相册、有相册按归属过滤；通知 `CONTENT_POST` 定位动态、`CONTENT_PHOTO` 进入相册；未登录/待审核/外挂提示）→ 活动详情「分享活动」（5:4 动态封面、分享标题「<活动名> · 活动邀请」、生成失败回退静态图；已登录触发转发/朋友圈后管理后台操作日志出现 `ACTIVITY_SHARE`，未登录分享不记录）→ 球队 → 我的（通知已读、我的报名取消、编辑资料、头像）→ 退出登录 → 冷启动重登；另验手机号+密码登录、杀进程后冷启动保持登录。iOS、Android 各一台。
