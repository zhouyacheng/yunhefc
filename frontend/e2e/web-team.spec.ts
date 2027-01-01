import { expect, test, type Page } from '@playwright/test';

import { collectConsoleErrors } from './support';

function currentShanghaiSeason(): string {
  return String(new Date(Date.now() + 8 * 60 * 60 * 1000).getUTCFullYear());
}

const PLAYER_MATCH_ROW = {
  matchId: 1002,
  startAt: '2026-11-02T04:00:00+08:00',
  season: '2026',
  seasonMatchNo: 2,
  totalMatchNo: 2,
  homeTeamName: '橙队',
  awayTeamName: '兰队',
  scoreHome: 2,
  scoreAway: 2,
  goals: 2,
  assists: 0,
};

/** C18 前端夹具：避开本地库报名状态残留，后端口径由 TeamPlayerMatchesIT 保证。 */
async function stubPlayerMatches(page: Page): Promise<void> {
  await page.route(
    (url) => url.pathname === '/api/v1/c/team/players/1002/matches',
    (route) => {
      const season = new URL(route.request().url()).searchParams.get('season') ?? '2026';
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            player: {
              id: 1002,
              name: '测试后卫01',
              jersey: 22,
              position: 1,
              positionLabel: 'DEFENDER',
              region: '上海',
              skill: 4.25,
            },
            season,
            items: season === '2026' ? [PLAYER_MATCH_ROW] : [],
          },
        }),
      });
    },
  );
}


/** C18 点击跳转 C03 的夹具：桩化比赛详情、事件与赛季接口，隔离本地后端数据。 */
async function stubMatchDetail(page: Page): Promise<void> {
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches/1002',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            id: 1002,
            title: '队内赛',
            type: 0,
            typeLabel: 'INTERNAL',
            startAt: '2026-11-02T16:00:00+08:00',
            endAt: '2026-11-02T18:00:00+08:00',
            venue: '聚龙足球场',
            season: '2026',
            homeTeamName: '橙队',
            awayTeamName: '兰队',
            scoreHome: 2,
            scoreAway: 2,
            status: 4,
            statusLabel: 'FINISHED',
            totalMatchNo: 2,
            seasonMatchNo: 2,
            capacity: 16,
            guestCapacity: 4,
            waitlistCapacity: 4,
            confirmedCount: 16,
            guestCount: 0,
            waitlistCount: 0,
            format: '8人制',
            signupDeadline: '2026-11-01T20:00:00+08:00',
            cancelLock: '2026-11-01T20:01:00+08:00',
            version: 1,
            derivedScore: null,
            myRegistration: null,
          },
        }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches/seasons',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: { items: ['2026'] } }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches/1002/events',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: { items: [], derivedScore: null },
        }),
      }),
  );
}

test('C04 球队：四组名单、全量展示与公开字段', async ({ page }) => {
  // 种子比赛与统计固定在 2026 赛季，显式指定赛季避免跨年后默认当前赛季无数据。
  const season = '2026';
  const errors = collectConsoleErrors(page);
  const rosterRequests: string[] = [];
  const statsRequests: string[] = [];
  const seasonRequests: string[] = [];
  page.on('request', (request) => {
    const url = new URL(request.url());
    if (url.pathname === '/api/v1/c/team/players') {
      rosterRequests.push(url.search);
    } else if (url.pathname === '/api/v1/c/team/stats') {
      statsRequests.push(url.search);
    } else if (url.pathname === '/api/v1/c/matches/seasons') {
      seasonRequests.push(url.search);
    }
  });

  await page.goto('/team?season=2026');

  await expect(page.getByRole('heading', { name: '球队' })).toBeVisible();
  await expect(page.getByLabel('赛季')).toHaveValue(season);
  // 排行榜与固定小组入口已迁移到首页投票下方（P-200），球队页页头不再展示。
  await expect(page.locator('a[href="/leaderboards"]')).toHaveCount(0);
  await expect(page.locator('a[href="/fixed-groups"]')).toHaveCount(0);

  const titles = page.locator('.team-group__title');
  await expect(titles).toHaveCount(4);
  await expect(titles.nth(0)).toContainText('前锋');
  await expect(titles.nth(1)).toContainText('中场');
  await expect(titles.nth(2)).toContainText('后卫');
  await expect(titles.nth(3)).toContainText('门将');

  // 种子中场共 19 人：首屏一次取全量，直接展示全部球员，无展开/收起入口。
  const midfield = page.locator('.team-group').nth(1);
  await expect(titles.nth(1)).toContainText('19 人');
  await expect(midfield.locator('.player-card')).toHaveCount(19);
  await expect(midfield.getByText('测试中场11')).toBeVisible();
  await expect(midfield.getByRole('button', { name: '展开更多' })).toHaveCount(0);
  await expect(midfield.getByRole('button', { name: '收起' })).toHaveCount(0);

  // 名单只请求一次且为全量；三个请求都显式带当前赛季。
  expect(rosterRequests).toHaveLength(1);
  expect(rosterRequests[0]).toContain('all=true');
  expect(rosterRequests[0]).toContain(`season=${season}`);
  expect(statsRequests).toHaveLength(1);
  expect(statsRequests[0]).toContain(`season=${season}`);
  expect(seasonRequests).toHaveLength(1);

  // 公开字段范围：不含手机号（含脱敏格式），不含外挂球员，含本赛季统计。
  const rosterText = await page.locator('.team-groups').innerText();
  expect(rosterText).not.toMatch(/1\d{10}|1\d{2}\*{4}\d{4}/);
  await expect(page.getByText('测试外挂01')).toHaveCount(0);
  await expect(page.getByText('外挂')).toHaveCount(0);

  // 出场取 PLR-01 matchCount：种子中 1006 仅在已结束的 1002 场 CONFIRMED。
  const card = midfield.locator('.player-card').filter({ hasText: '测试中场01' });
  await expect(card.locator('.player-card__stats')).toContainText('出场 1');
  await expect(card.locator('.player-card__stats')).toContainText('进球 0');

  expect(errors).toEqual([]);
});

test('C04 球队：切换赛季更新 URL、请求与统计', async ({ page }) => {
  const current = currentShanghaiSeason();
  const errors = collectConsoleErrors(page);
  const rosterRequests: string[] = [];
  const statsRequests: string[] = [];
  page.on('request', (request) => {
    const url = new URL(request.url());
    if (url.pathname === '/api/v1/c/team/players') {
      rosterRequests.push(url.search);
    } else if (url.pathname === '/api/v1/c/team/stats') {
      statsRequests.push(url.search);
    }
  });
  // MAT-14 后端覆盖由后端 IT 保证；这里补充一个历史赛季以验证切换交互。
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches/seasons',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: { items: [current, '2025'] } }),
      }),
  );

  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/team');

  const select = page.getByLabel('赛季');
  await expect(select).toBeVisible();
  await expect(select).toHaveValue(current);

  await select.selectOption('2025');
  await expect(page).toHaveURL(/\/team\?season=2025$/);
  await expect(select).toHaveValue('2025');
  await expect(page.locator('a[href="/leaderboards"]')).toHaveCount(0);
  await expect(page.locator('.team-group__title')).toHaveCount(4);
  expect(rosterRequests.some((search) => search.includes('season=2025'))).toBe(true);
  expect(statsRequests.some((search) => search.includes('season=2025'))).toBe(true);

  const card = page
    .locator('.team-group')
    .nth(1)
    .locator('.player-card')
    .filter({ hasText: '测试中场01' });
  await expect(card.locator('.player-card__stats')).toContainText('出场 0');
  await expect(card.locator('.player-card__stats')).toContainText('进球 0');

  // 星级按半星粒度展示，aria-label 保留两位小数。
  const defenderCard = page
    .locator('.team-group')
    .nth(2)
    .locator('.player-card')
    .filter({ hasText: '测试后卫01' });
  await expect(defenderCard.locator('.player-card__stars .skill-star--full')).toHaveCount(4);
  await expect(defenderCard.locator('.player-card__stars .skill-star--empty')).toHaveCount(1);
  await expect(defenderCard.locator('.player-card__stars .skill-stars')).toHaveAttribute(
    'aria-label',
    '星级 4.25/5',
  );
  const halfStarCard = page
    .locator('.team-group')
    .nth(2)
    .locator('.player-card')
    .filter({ hasText: '测试后卫04' });
  await expect(halfStarCard.locator('.player-card__stars .skill-star--full')).toHaveCount(4);
  await expect(halfStarCard.locator('.player-card__stars .skill-star--half')).toHaveCount(1);
  await expect(halfStarCard.locator('.player-card__stars .skill-star--empty')).toHaveCount(0);
  await expect(halfStarCard.locator('.player-card__stars')).not.toContainText('½');

  await select.selectOption(current);
  await expect(page).toHaveURL(/\/team$/);
  expect(rosterRequests[rosterRequests.length - 1]).toContain(`season=${current}`);
  expect(statsRequests[statsRequests.length - 1]).toContain(`season=${current}`);

  expect(errors).toEqual([]);
});

test('C04 球队：统计延迟不阻塞名单', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route(
    (url) => url.pathname === '/api/v1/c/team/stats',
    async (route) => {
      await new Promise((resolve) => setTimeout(resolve, 1500));
      await route.continue();
    },
  );

  await page.goto('/team');
  await expect(page.locator('.team-group__title')).toHaveCount(4);

  // 名单先于统计渲染：统计仍挂起时显示降级值，返回后自动补齐。
  const card = page
    .locator('.team-group')
    .nth(1)
    .locator('.player-card')
    .filter({ hasText: '测试中场01' });
  await expect(card.locator('.player-card__stats')).toContainText('进球 —');
  await expect(card.locator('.player-card__stats')).toContainText('进球 0', { timeout: 5000 });

  expect(errors).toEqual([]);
});

test('C04 球队：统计缺失时降级展示', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  let statsRequests = 0;
  await page.route(
    (url) => url.pathname === '/api/v1/c/team/stats',
    async (route) => {
      statsRequests += 1;
      // 200 + 业务错误 envelope：不产生浏览器资源错误日志。
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 50001, message: '统计暂不可用', data: null }),
      });
    },
  );

  await page.goto('/team?season=2026');
  await expect(page.locator('.team-group__title')).toHaveCount(4);
  await expect.poll(() => statsRequests).toBe(1);

  const card = page
    .locator('.team-group')
    .nth(1)
    .locator('.player-card')
    .filter({ hasText: '测试中场01' });
  // 出场来自 PLR-01 matchCount，统计不可用不影响该值。
  await expect(card.locator('.player-card__stats')).toContainText('出场 1');
  await expect(card.locator('.player-card__stats')).toContainText('进球 —');
  await expect(card.locator('.player-card__stats')).toContainText('助攻 —');

  expect(errors).toEqual([]);
});

test('C18 球员个人比赛数据：从球队页下钻并展示逐场数据', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const matchRequests: string[] = [];
  page.on('request', (request) => {
    const url = new URL(request.url());
    if (url.pathname.startsWith('/api/v1/c/team/players/')) {
      matchRequests.push(`${url.pathname}${url.search}`);
    }
  });
  await stubPlayerMatches(page);

  await page.goto('/team?season=2026');
  const card = page.locator('.player-card').filter({ hasText: '测试后卫01' });
  await expect(card).toBeVisible();
  await card.click();

  await expect(page).toHaveURL(/\/team\/1002(\?season=2026)?$/);
  await expect(page.getByRole('heading', { name: '测试后卫01' })).toBeVisible();

  // 本地库可能残留其他已结束场次；断言种子场次本身，不锁定总行数。
  const row = page.locator('.player-match-row').filter({ hasText: '2026赛季第2场（累计2场）' });
  await expect(row).toHaveCount(1);
  await expect(row).toContainText('2026-11-02');
  await expect(row).toContainText('2026赛季第2场（累计2场）');
  await expect(row).toContainText('橙队 2 : 2 兰队');
  await expect(row.locator('.stat b').nth(0)).toHaveText('2');
  await expect(row.locator('.stat b').nth(1)).toHaveText('0');
  await expect(row).toHaveAttribute('href', '/matches/1002');
  const stats = page.locator('.player-detail-card .player-card__stats');
  await expect(stats).toContainText('出场 1');
  await expect(stats).toContainText('进球 2');
  await expect(stats).toContainText('助攻 0');
  expect(matchRequests.some((value) => value.startsWith('/api/v1/c/team/players/1002/matches'))).toBe(
    true,
  );

  await page.getByRole('link', { name: '返回球队' }).click();
  await expect(page).toHaveURL(/\/team(\?season=2026)?$/);
  expect(errors).toEqual([]);
});

test('C18 球员个人比赛数据：点击逐场行进入对应比赛详情', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await stubPlayerMatches(page);
  await stubMatchDetail(page);

  await page.goto('/team/1002?season=2026');
  const row = page.locator('.player-match-row').filter({ hasText: '2026赛季第2场（累计2场）' });
  await expect(row).toHaveAttribute('href', '/matches/1002');
  await Promise.all([page.waitForURL(/\/matches\/1002$/), row.click()]);
  expect(errors).toEqual([]);
});

test('C18 球员个人比赛数据：切换赛季无比赛时列表留空', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await stubPlayerMatches(page);
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches/seasons',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: { items: ['2026', '2025'] } }),
      }),
  );

  await page.goto('/team/1002?season=2026');
  await expect(
    page.locator('.player-match-row').filter({ hasText: '2026赛季第2场（累计2场）' }),
  ).toHaveCount(1);
  await page.getByLabel('赛季', { exact: true }).selectOption('2025');
  await expect(page).toHaveURL(/season=2025/);
  await expect(page.locator('.player-match-row')).toHaveCount(0);
  await expect(page.getByLabel('赛季', { exact: true })).toHaveValue('2025');
  await expect(page.getByText(/赛季，共/)).toHaveCount(0);
  await expect(page.getByText('该赛季还没有已结束的比赛。')).toHaveCount(0);
  expect(errors).toEqual([]);
});
