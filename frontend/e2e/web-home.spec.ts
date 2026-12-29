import { expect, test } from '@playwright/test';

import { collectConsoleErrors, expectHomeHeroCrestAndAdminAction, loginAs } from './support';

test('C01 首页：访客看到 Hero 并引导登录', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const meRequests: string[] = [];
  page.on('request', (request) => {
    if (new URL(request.url()).pathname === '/api/v1/c/me') {
      meRequests.push(request.url());
    }
  });

  await page.goto('/');

  // Hero 取全部比赛里开赛时间最大的一条：种子数据中为 1006。
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await expect(page.locator('.home-hero__meta span').first()).toContainText(
    /\d{1,2}月\d{1,2}日 周. \d{2}:\d{2} · /,
  );
  await expect(page.locator('.home-hero__meta span').nth(1)).toContainText(
    /赛季第\d+场（累计\d+场）/,
  );
  await expect(page.getByRole('button', { name: '登录后报名' })).toBeVisible();
  await expectHomeHeroCrestAndAdminAction(page, { adminAction: false });
  // P-134：Hero 不再提供「活动」按钮；活动入口位于「最近比赛」区块之后。
  await expect(
    page.locator('.home-hero').getByRole('button', { name: '活动', exact: true }),
  ).toHaveCount(0);
  expect(
    await page.locator('.home-section').evaluateAll((els) =>
      els.map((el) => {
        if (el.classList.contains('home-posts')) return 'posts';
        if (el.classList.contains('home-entries')) return 'entries';
        return 'matches';
      }),
    ),
  ).toEqual(['matches', 'entries']);
  // 最近比赛取 Hero 之后的 3 场：1001、1003、1005。
  // 排行榜与账本已上线，二期能力只保留占位卡（不含排行榜/账本）。
  await expect(page.locator('.feature-card').filter({ hasText: '排行榜与身价' })).toHaveCount(0);
  // P-172：C01 首页不再展示「公众号提醒」占位卡。
  await expect(page.locator('.feature-card').filter({ hasText: '公众号提醒' })).toHaveCount(0);
  // P-173：C01 首页不再展示「AI 身价」占位卡（永久不做）。
  await expect(page.locator('.feature-card').filter({ hasText: 'AI 身价' })).toHaveCount(0);
  // P-175 转正（实施票 05）：投票占位卡移除，二期网格仅剩资产与荣誉。
  await expect(page.locator('.feature-card').filter({ hasText: '投票' })).toHaveCount(0);
  await expect(page.locator('.feature-card').filter({ hasText: '资产与荣誉' })).toBeVisible();
  // P-134：活动入口访客可见；P-132：访客无 ledger:view:any，不展示账本入口。
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/ledger"]')).toHaveCount(0);
  // P-187：赞助入口公开常驻，位于动态下方、投票上方。
  await expect(page.locator('.home-entry[href="/sponsors"]')).toBeVisible();
  // 投票入口卡仅登录的正式球员与管理员可见，访客不展示。
  await expect(page.locator('.home-entry[href="/votes"]')).toHaveCount(0);
  // P-200：排行榜公开常驻，固定小组仅正式球员与管理员可见。
  await expect(page.locator('.home-entry[href="/leaderboards"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/fixed-groups"]')).toHaveCount(0);
  // 分组规则公开只读常驻。
  await expect(page.locator('.home-entry[href="/grouping-rules"]')).toBeVisible();
  // 动态不再提供首页入口；访客不可见最近动态区块。
  await expect(page.locator('.home-entry[href="/posts"]')).toHaveCount(0);
  await expect(page.locator('.home-posts')).toHaveCount(0);
  await expect(page.getByRole('heading', { name: '最近比赛' })).toBeVisible();
  await expect(page.locator('.home-entries').getByRole('heading', { name: '更多' })).toBeVisible();
  await expect(page.locator('.home-section .match-card')).toHaveCount(3);
  await expect(page.locator('.home-section .match-card-link[href="/matches/1006"]')).toHaveCount(0);
  await expect(page.locator('.home-section .match-card-link').first()).toHaveAttribute(
    'href',
    '/matches/1001',
  );
  await expect(page.locator('.van-tabbar-item--active')).toContainText('首页');

  await page.getByRole('button', { name: '登录后报名' }).click();
  await expect(page).toHaveURL(/\/login\?redirect=/);
  expect(new URL(page.url()).searchParams.get('redirect')).toBe('/');

  expect(meRequests).toEqual([]);
  expect(errors).toEqual([]);
});

test('C01 首页：登录球员看到最近一场与报名队列', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAs(page);

  await expect(page.locator('.van-tabbar-item--active')).toContainText('比赛');

  await page.locator('.van-tabbar-item').filter({ hasText: '首页' }).click();
  await expect(page).toHaveURL(/\/$/);
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await expect(page.locator('.van-tabbar-item--active')).toContainText('首页');

  const formalQueue = page.locator('.hero-queue__item').first();
  await expect(formalQueue).toContainText('30 / 30');
  await expect(
    page.locator('.home-section .match-card').first().locator('.match-card__stat'),
  ).toHaveCount(3);
  await expect(page.locator('.hero-queue__item').nth(1)).toContainText('4 / 4');
  // 1002 已在 1006 场报名，CTA 直接进入详情。
  await expect(page.getByRole('button', { name: '查看详情' })).toBeVisible();
  await expect(page.locator('.hint').filter({ hasText: '已报名' })).toBeVisible();
  // 入口顺序为活动、账本、赞助、投票、看板、排行榜、相互配合（P-242）、固定小组、分组规则；动态不再作为入口。
  expect(
    await page
      .locator('.home-entry')
      .evaluateAll((els) => els.map((el) => el.getAttribute('href'))),
  ).toEqual([
    '/activities',
    '/ledger',
    '/sponsors',
    '/votes',
    '/dashboard',
    '/leaderboards',
    '/cooperation',
    '/fixed-groups',
    '/grouping-rules',
  ]);
  await expect(page.locator('.home-entry[href="/posts"]')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C01 首页：报名后静默刷新失败可重试', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  let listCalls = 0;

  // 种子 Hero 1006 中 1002 已报名；仅改写列表响应把可报名的 1005 置顶，
  // 报名仍走真实 POST，静默刷新失败一次后验证「重试刷新」与队列恢复。
  // 报名保留给后续 web-match-detail 的递补用例复用，种子重放会清理。
  await page.route(
    (url) =>
      url.pathname === '/api/v1/c/matches' &&
      url.searchParams.get('sort') === 'startAt:desc' &&
      url.searchParams.get('pageSize') === '4',
    async (route) => {
      listCalls += 1;
      if (listCalls === 2) {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ code: 50001, message: '刷新失败', data: null }),
        });
        return;
      }
      const response = await route.fetch();
      const body = await response.json();
      const items = body.data.items as Array<{ id: number }>;
      const hero = items.find((item) => item.id === 1005);
      if (hero) {
        body.data.items = [hero, ...items.filter((item) => item.id !== 1005)];
      }
      await route.fulfill({ response, json: body });
    },
  );

  await loginAs(page);
  await page.locator('.van-tabbar-item').filter({ hasText: '首页' }).click();
  await expect(page).toHaveURL(/\/$/);
  await expect(page.getByRole('button', { name: '报名', exact: true })).toBeVisible();

  const formalQueue = page.locator('.hero-queue__item').first();
  const confirmedCount = async (): Promise<number> => {
    const text = await formalQueue.innerText();
    return Number(text.match(/(\d+)\s*\/\s*(\d+)/)?.[1] ?? 0);
  };
  const initialConfirmed = await confirmedCount();

  const responsePromise = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005/registrations' &&
      response.request().method() === 'POST',
  );
  await page.getByRole('button', { name: '报名', exact: true }).click();
  expect((await responsePromise).ok()).toBe(true);

  await expect(page.getByText('刷新失败')).toBeVisible();
  await expect(page.getByRole('button', { name: '重试刷新' })).toBeVisible();

  await page.getByRole('button', { name: '重试刷新' }).click();
  await expect(page.getByRole('button', { name: '重试刷新' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '查看详情' })).toBeVisible();
  await expect(page.locator('.hint').filter({ hasText: '已报名' })).toBeVisible();
  await expect.poll(confirmedCount).toBe(initialConfirmed + 1);
  expect(errors).toEqual([]);
});

test('C01 首页：加载失败可重试', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  let failed = false;

  await page.route(
    (url) => url.pathname === '/api/v1/c/matches',
    async (route) => {
      if (!failed) {
        failed = true;
        // 用 200 + 业务错误 envelope：让 api-client 抛 ApiError，同时不产生浏览器资源错误日志。
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ code: 50001, message: '服务暂不可用', data: null }),
        });
        return;
      }
      await route.continue();
    },
  );

  await page.goto('/');
  await expect(page.getByText('服务暂不可用')).toBeVisible();

  await page.getByRole('button', { name: '重试' }).click();
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);

  expect(errors).toEqual([]);
});

test('C01 首页：无比赛显示空态', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.route(
    (url) => url.pathname === '/api/v1/c/matches',
    async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'success',
          data: { items: [], total: 0, page: 1, pageSize: 3, totalPages: 0 },
          requestId: 'e2e-empty-home',
        }),
      });
    },
  );

  await page.goto('/');
  await expect(page.getByText('暂无比赛')).toBeVisible();
  await expect(page.getByRole('button', { name: '去比赛' })).toBeVisible();

  // P-134：无比赛时活动入口仍展示，且位于空态之后；P-187 赞助入口同样常驻；账本入口对访客不可见。
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/sponsors"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/ledger"]')).toHaveCount(0);
  // P-200：排行榜公开常驻；P-242 相互配合公开常驻；固定小组仅正式球员与管理员可见，访客不展示；分组规则公开只读常驻。
  await expect(page.locator('.home-entry[href="/leaderboards"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/cooperation"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/fixed-groups"]')).toHaveCount(0);
  await expect(page.locator('.home-entry[href="/grouping-rules"]')).toBeVisible();
  expect(
    await page
      .locator('.home-empty, .home-entry')
      .evaluateAll((els) =>
        els.map((el) => (el.classList.contains('home-empty') ? 'empty' : 'entry')),
      ),
  ).toEqual(['empty', 'entry', 'entry', 'entry', 'entry', 'entry']);

  expect(errors).toEqual([]);
});

test('C 端公告条：全站页面仅登录可见、轮播、失败静默', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const messageRequests: string[] = [];
  page.on('request', (request) => {
    if (new URL(request.url()).pathname === '/api/v1/c/messages') {
      messageRequests.push(request.url());
    }
  });

  await page.goto('/');
  await expect(page.locator('.site-notice')).toHaveCount(0);
  expect(messageRequests).toEqual([]);

  await loginAs(page);
  await page.route('**/api/v1/c/messages', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        data: {
          items: [
            {
              id: 1,
              title: '公告 A',
              content: '内容 A',
              publishedAt: '2026-12-13T10:00:00+08:00',
            },
            {
              id: 2,
              title: '公告 B',
              content: '内容 B',
              publishedAt: '2026-12-12T10:00:00+08:00',
            },
          ],
        },
        requestId: 'e2e-message',
      }),
    }),
  );

  await page.locator('.van-tabbar-item').filter({ hasText: '首页' }).click();
  await expect(page.locator('.site-notice__text')).toContainText('内容 A');
  await expect(page.locator('.site-notice__title')).toHaveCount(0);
  await expect(page.locator('.site-notice__counter')).toHaveText('1 / 2');
  await expect(page.getByRole('button', { name: '关闭公告' })).toBeVisible();
  await expect(page.locator('.site-notice')).toBeVisible();
  expect(messageRequests.length).toBeGreaterThan(0);

  await page.waitForTimeout(4_500);
  await expect(page.locator('.site-notice__text')).toContainText('内容 B');
  await expect(page.locator('.site-notice__counter')).toHaveText('2 / 2');

  // 关闭只对本次页面会话生效；切换页面与重新进入首页再次展示（P-270 全站公告条）。
  await page.getByRole('button', { name: '关闭公告' }).click();
  await expect(page.locator('.site-notice')).toHaveCount(0);
  await page.locator('.van-tabbar-item').filter({ hasText: '比赛' }).click();
  await expect(page).toHaveURL(/\/matches$/);
  await expect(page.locator('.site-notice__text')).toContainText('内容 A');
  await expect(page.locator('.site-notice__counter')).toHaveText('1 / 2');
  await page.locator('.van-tabbar-item').filter({ hasText: '首页' }).click();
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await page.reload();
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await expect(page.locator('.site-notice__text')).toContainText('内容 A');
  await expect(page.locator('.site-notice__counter')).toHaveText('1 / 2');

  // 无已发布消息时整条隐藏。
  await page.unroute('**/api/v1/c/messages');
  await page.route('**/api/v1/c/messages', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        data: { items: [] },
        requestId: 'e2e-message-empty',
      }),
    }),
  );
  await page.reload();
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await expect(page.locator('.site-notice')).toHaveCount(0);

  // 失败静默：不展示公告条，首页其余内容正常。
  await page.unroute('**/api/v1/c/messages');
  await page.route('**/api/v1/c/messages', (route) => route.fulfill({ status: 500, body: '{}' }));
  await page.reload();
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await expect(page.locator('.site-notice')).toHaveCount(0);

  // 失败场景会由浏览器记录一次 500 资源错误，属预期；其余 console error 仍需为零。
  expect(errors.filter((line) => !line.includes('status of 500'))).toEqual([]);
});

test('C01 首页：B09 首页功能菜单配置隐藏对应入口（P-232）', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route('**/api/v1/c/home/menus', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        data: {
          homeMenus: {
            activities: true,
            ledger: false,
            posts: false,
            sponsors: false,
            votes: false,
            dashboard: false,
            leaderboards: false,
            cooperation: false,
            fixedGroups: false,
            groupingRules: false,
          },
        },
        requestId: 'e2e-home-menus',
      }),
    }),
  );

  await page.goto('/');
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();
  for (const href of ['/sponsors', '/leaderboards', '/grouping-rules']) {
    await expect(page.locator(`.home-entry[href="${href}"]`)).toHaveCount(0);
  }

  await page.unroute('**/api/v1/c/home/menus');
  await page.route('**/api/v1/c/home/menus', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        data: {
          homeMenus: {
            activities: false,
            ledger: false,
            posts: false,
            sponsors: false,
            votes: false,
            dashboard: false,
            leaderboards: false,
            cooperation: false,
            fixedGroups: false,
            groupingRules: false,
          },
        },
        requestId: 'e2e-home-menus-all-hidden',
      }),
    }),
  );
  await page.reload();
  await expect(page.locator('.home-hero__teams')).toContainText(/橙队.*兰队/);
  await expect(page.locator('.home-entries')).toHaveCount(0);

  // 隐藏仅影响首页入口，分组规则页直达仍可访问。
  await page.goto('/grouping-rules');
  await expect(page.getByRole('heading', { name: '分组规则' })).toBeVisible();

  expect(errors).toEqual([]);
});
