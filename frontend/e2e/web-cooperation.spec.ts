import { expect, test } from '@playwright/test';

import { collectConsoleErrors, loginAs } from './support';

const PLAYERS = [
  { playerId: 9, name: '保利尼奥', jersey: 9, assists: 29, assistedGoals: 28 },
  { playerId: 29, name: '郜林', jersey: 29, assists: 23, assistedGoals: 19 },
  { playerId: 6, name: '冯潇霆', jersey: 6, assists: 22, assistedGoals: 16 },
  { playerId: 25, name: '邹正', jersey: 25, assists: 21, assistedGoals: 22 },
  { playerId: 11, name: '高拉特', jersey: 11, assists: 21, assistedGoals: 26 },
  { playerId: 24, name: '塔利斯卡', jersey: 24, assists: 21, assistedGoals: 30 },
  { playerId: 3, name: '梅方', jersey: 3, assists: 19, assistedGoals: 13 },
  { playerId: 10, name: '郑智', jersey: 10, assists: 18, assistedGoals: 10 },
  { playerId: 5, name: '张琳芃', jersey: 5, assists: 12, assistedGoals: 13 },
  { playerId: 23, name: '邓涵文', jersey: 23, assists: 12, assistedGoals: 15 },
  { playerId: 16, name: '黄博文', jersey: 16, assists: 8, assistedGoals: 3 },
  { playerId: 19, name: '曾诚', jersey: 19, assists: 7, assistedGoals: 16 },
  { playerId: 33, name: '钟义浩', jersey: 33, assists: 7, assistedGoals: 9 },
  { playerId: 17, name: '杨立瑜', jersey: 17, assists: 3, assistedGoals: 3 },
];

const COOPERATION_FIXTURE = {
  players: PLAYERS,
  cells: [
    { fromPlayerId: 11, toPlayerId: 24, count: 5 },
    { fromPlayerId: 24, toPlayerId: 11, count: 8 },
    { fromPlayerId: 25, toPlayerId: 29, count: 5 },
    { fromPlayerId: 29, toPlayerId: 25, count: 6 },
    { fromPlayerId: 25, toPlayerId: 11, count: 5 },
    { fromPlayerId: 11, toPlayerId: 25, count: 5 },
    { fromPlayerId: 9, toPlayerId: 10, count: 3 },
    { fromPlayerId: 10, toPlayerId: 9, count: 6 },
    { fromPlayerId: 11, toPlayerId: 9, count: 3 },
    { fromPlayerId: 9, toPlayerId: 11, count: 5 },
  ],
  topPairs: [
    { firstPlayerId: 11, secondPlayerId: 24, total: 13, firstToSecond: 5, secondToFirst: 8 },
    { firstPlayerId: 25, secondPlayerId: 29, total: 11, firstToSecond: 5, secondToFirst: 6 },
    { firstPlayerId: 25, secondPlayerId: 11, total: 10, firstToSecond: 5, secondToFirst: 5 },
    { firstPlayerId: 9, secondPlayerId: 10, total: 9, firstToSecond: 3, secondToFirst: 6 },
    { firstPlayerId: 11, secondPlayerId: 9, total: 8, firstToSecond: 3, secondToFirst: 5 },
    { firstPlayerId: 29, secondPlayerId: 11, total: 7, firstToSecond: 4, secondToFirst: 3 },
    { firstPlayerId: 6, secondPlayerId: 29, total: 6, firstToSecond: 2, secondToFirst: 4 },
    { firstPlayerId: 3, secondPlayerId: 24, total: 5, firstToSecond: 1, secondToFirst: 4 },
    { firstPlayerId: 10, secondPlayerId: 24, total: 4, firstToSecond: 4, secondToFirst: 0 },
    { firstPlayerId: 5, secondPlayerId: 23, total: 3, firstToSecond: 2, secondToFirst: 1 },
  ],
  totalAssists: 223,
  guestInvolvedAssists: 2,
};

async function mockCooperation(page: import('@playwright/test').Page, data: unknown): Promise<void> {
  await page.route('**/api/v1/c/team/cooperation', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ code: 0, message: 'success', data, requestId: 'e2e-cooperation' }),
    }),
  );
}

test('C20 相互配合：访客可查看分块矩阵、前 10 表格与条形图', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  // 窄屏下矩阵块横向滚动，验证左侧「从」与球员行标签列固定。
  await page.setViewportSize({ width: 480, height: 900 });
  await mockCooperation(page, COOPERATION_FIXTURE);

  await page.goto('/cooperation');
  await expect(page.getByRole('heading', { level: 1, name: '相互配合' })).toBeVisible();
  await expect(page.getByText('已结束比赛的相互配合统计，排除进球无助攻数据')).toBeVisible();
  await expect(page.getByRole('heading', { level: 2, name: '相互配合前 10 名球员' })).toBeVisible();
  await expect(page.getByTestId('cooperation-guest-hint')).toContainText(
    '另有 2 次助攻涉及外挂球员，已计入对应球员总计，不在矩阵与前 10 名球员中展示',
  );

  // 14 名球员拆成 11+3 两行块，每行 2 个列块；单元格按配合次数着热力档位。
  await expect(page.getByTestId('cooperation-block-row')).toHaveCount(2);
  await expect(page.getByTestId('cooperation-block')).toHaveCount(4);
  await expect(page.getByTestId('cooperation-grand-total')).toHaveText('223');
  await expect(page.getByTestId('cooperation-row-total').first()).toHaveText('29');
  await expect(page.getByTestId('cooperation-matrix-grid')).toContainText('高拉特');
  await expect(page.locator('.cooperation-cell--heat-3').first()).toBeVisible();

  // 横向滚动时左侧「从」与球员行标签列保持固定（sticky）。
  const matrixRow = page.locator('.cooperation-block-row').first();
  const axisLabel = matrixRow.locator('.cooperation-axis-label');
  const rowLabel = matrixRow.locator('.cooperation-row-label').first();
  await expect(axisLabel).toHaveCSS('position', 'sticky');
  await expect(rowLabel).toHaveCSS('position', 'sticky');
  const axisBefore = await axisLabel.boundingBox();
  const labelBefore = await rowLabel.boundingBox();
  await matrixRow.evaluate((el) => {
    el.scrollLeft = 240;
  });
  await expect.poll(() => matrixRow.evaluate((el) => el.scrollLeft)).toBeGreaterThan(0);
  const axisAfter = await axisLabel.boundingBox();
  const labelAfter = await rowLabel.boundingBox();
  expect(axisAfter?.x).toBe(axisBefore?.x);
  expect(labelAfter?.x).toBe(labelBefore?.x);

  // 前 10 明细表与 ECharts 条形图。
  const rows = page.locator('[data-testid="cooperation-top-table"] tbody tr');
  await expect(rows).toHaveCount(10);
  await expect(rows.first()).toContainText('高拉特');
  await expect(rows.first()).toContainText('塔利斯卡');
  await expect(rows.first().locator('td')).toHaveText(['13', '5', '8']);
  await expect(rows.last()).toContainText('张琳芃');
  await expect(rows.last()).toContainText('邓涵文');
  await expect(rows.last().locator('td')).toHaveText(['3', '2', '1']);
  await expect(page.getByTestId('cooperation-top').getByTestId('echart')).toHaveCount(1);

  expect(errors).toEqual([]);
});

test('C20 相互配合：无数据展示空态', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockCooperation(page, {
    players: [],
    cells: [],
    topPairs: [],
    totalAssists: 0,
    guestInvolvedAssists: 0,
  });

  await page.goto('/cooperation');
  await expect(page.getByTestId('cooperation-empty')).toContainText('暂无助攻配合数据');
  await expect(page.getByTestId('cooperation-matrix')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C20 相互配合：仅有外挂事件时仍展示提示条与空态', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockCooperation(page, {
    players: [],
    cells: [],
    topPairs: [],
    totalAssists: 2,
    guestInvolvedAssists: 2,
  });

  await page.goto('/cooperation');
  await expect(page.getByTestId('cooperation-guest-hint')).toContainText(
    '另有 2 次助攻涉及外挂球员',
  );
  await expect(page.getByTestId('cooperation-empty')).toContainText('暂无助攻配合数据');
  await expect(page.getByTestId('cooperation-matrix')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C20 相互配合：加载失败可重试', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  let calls = 0;
  await page.route('**/api/v1/c/team/cooperation', async (route) => {
    calls += 1;
    if (calls === 1) {
      await route.fulfill({ status: 500, body: '{}' });
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'success',
        data: { ...COOPERATION_FIXTURE, guestInvolvedAssists: 0 },
        requestId: 'e2e-cooperation-retry',
      }),
    });
  });

  await page.goto('/cooperation');
  await expect(page.getByTestId('cooperation-error')).toContainText('加载失败');
  await page.getByRole('button', { name: '重试' }).click();
  await expect(page.getByTestId('cooperation-grand-total')).toHaveText('223');
  await expect(page.getByTestId('cooperation-guest-hint')).toHaveCount(0);

  expect(errors.filter((line) => !line.includes('status of 500'))).toEqual([]);
});

test('C01 首页：相互配合入口位于排行榜之后、固定小组之前，受 B09 开关控制', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockCooperation(page, COOPERATION_FIXTURE);
  await loginAs(page);
  await page.goto('/');

  const entries = page.locator('.home-entry');
  await expect(page.locator('.home-entry[href="/cooperation"]')).toBeVisible();
  const hrefs = await entries.evaluateAll((els) =>
    els.map((el) => el.getAttribute('href') ?? ''),
  );
  expect(hrefs.indexOf('/cooperation')).toBe(hrefs.indexOf('/leaderboards') + 1);
  expect(hrefs.indexOf('/fixed-groups')).toBe(hrefs.indexOf('/cooperation') + 1);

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
            activities: true,
            ledger: true,
            posts: true,
            sponsors: true,
            votes: true,
            dashboard: true,
            leaderboards: true,
            cooperation: false,
            fixedGroups: true,
            groupingRules: true,
          },
        },
        requestId: 'e2e-home-menus-cooperation',
      }),
    }),
  );
  await page.reload();
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/cooperation"]')).toHaveCount(0);

  // 隐藏仅影响首页入口，页面直达仍可访问。
  await page.goto('/cooperation');
  await expect(page.getByTestId('cooperation-grand-total')).toHaveText('223');

  expect(errors).toEqual([]);
});
