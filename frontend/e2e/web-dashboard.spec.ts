import { expect, test, type Page } from '@playwright/test';

import { collectConsoleErrors, loginAs } from './support';

const DASHBOARD_FIXTURE = {
  window: { fromMonth: '2026-01', toMonth: '2026-12' },
  charts: {
    members: true,
    positions: true,
    goals: true,
    monthlyGoals: true,
    registrations: true,
    regions: true,
    ledger: true,
  },
  members: { formalCount: 12, guestCount: 3 },
  positions: [
    { position: 0, positionLabel: 'GOALKEEPER', count: 2 },
    { position: 1, positionLabel: 'DEFENDER', count: 6 },
    { position: 2, positionLabel: 'MIDFIELDER', count: 5 },
    { position: 3, positionLabel: 'FORWARD', count: 3 },
  ],
  regions: [
    { region: '上海', regionLabel: '上海', count: 12 },
    { region: null, regionLabel: '未填写', count: 2 },
  ],
  seasonGoalsAssists: [
    { season: '2025', goals: 0, assists: 0 },
    { season: '2026', goals: 4, assists: 3 },
  ],
  monthlyGoalsAssists: Array.from({ length: 12 }, (_, index) => ({
    month: `2026-${String(index + 1).padStart(2, '0')}`,
    goals: index === 11 ? 4 : 0,
    assists: index === 11 ? 2 : 0,
  })),
  matchRegistrations: [
    {
      matchId: 1002,
      title: '橙队VS兰队',
      startAt: '2026-11-02T16:00:00+08:00',
      season: '2026',
      seasonMatchNo: 2,
      formalCount: 10,
      guestCount: 2,
    },
  ],
  ledgerMonthly: Array.from({ length: 12 }, (_, index) => ({
    month: `2026-${String(index + 1).padStart(2, '0')}`,
    income: index === 11 ? 1200 : 0,
    expense: index === 11 ? 800.5 : 0,
  })),
};

async function homeEntryHrefs(page: Page): Promise<string[]> {
  return page.locator('.home-entry').evaluateAll((els) =>
    els.map((el) => el.getAttribute('href') ?? ''),
  );
}

test('C01 首页：访客无看板入口，C19 引导登录', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.goto('/');

  await expect(page.locator('.home-entry[href="/dashboard"]')).toHaveCount(0);

  await page.goto('/dashboard');
  await expect(page.getByTestId('dashboard-guest')).toBeVisible();
  expect(errors).toEqual([]);
});

test('C19：外挂不可见', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await loginAs(page, '13910000016', 'Passw0rd!');
  await page.locator('.van-tabbar-item').filter({ hasText: '首页' }).click();
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/dashboard"]')).toHaveCount(0);
  await page.goto('/dashboard');
  await expect(page.getByTestId('dashboard-blocked')).toBeVisible();

  expect(errors).toEqual([]);
});

test('C19：正式球员看到六张图表与入口顺序', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAs(page);
  await page.locator('.van-tabbar-item').filter({ hasText: '首页' }).click();
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();

  const hrefs = await homeEntryHrefs(page);
  expect(hrefs).toContain('/dashboard');
  expect(hrefs.indexOf('/dashboard')).toBe(hrefs.indexOf('/votes') + 1);
  expect(hrefs.indexOf('/leaderboards')).toBe(hrefs.indexOf('/dashboard') + 1);

  await page.locator('.home-entry[href="/dashboard"]').click();
  await expect(page).toHaveURL(/\/dashboard$/);
  await expect(page.getByRole('heading', { level: 1, name: '球队看板' })).toBeVisible();
  await expect(page.getByTestId('echart')).toHaveCount(6);
  await expect(page.getByTestId('dashboard-members')).toContainText('正式队员');
  await expect(page.getByTestId('dashboard-members')).toContainText(/正式队员\s*\d+ 人/);
  await expect(page.getByTestId('dashboard-members')).toContainText('外挂');
  await expect(page.getByTestId('dashboard-members')).toContainText(/外挂\s*\d+ 人/);
  await expect(page.getByTestId('dashboard-positions')).toContainText('位置分布');
  await expect(page.getByTestId('dashboard-monthly-goals')).toContainText('月度进球 / 助攻');
  await expect(page.getByTestId('dashboard-ledger')).toContainText('每月账本收支');

  expect(errors).toEqual([]);
});

test('C19：按配置只渲染开启的图表', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAs(page);

  await page.route('**/api/v1/c/team/dashboard', async (route) => {
    await route.fulfill({
      status: 200,
      json: {
        code: 0,
        message: 'success',
        data: {
          ...DASHBOARD_FIXTURE,
          charts: {
            members: true,
            positions: false,
            goals: true,
            monthlyGoals: false,
            registrations: false,
            regions: false,
            ledger: false,
          },
        },
      },
    });
  });

  await page.goto('/dashboard');
  await expect(page.getByTestId('dashboard-goals')).toBeVisible();
  await expect(page.getByTestId('dashboard-monthly-goals')).toHaveCount(0);
  await expect(page.getByTestId('dashboard-positions')).toHaveCount(0);
  await expect(page.getByTestId('dashboard-registrations')).toHaveCount(0);
  await expect(page.getByTestId('dashboard-regions')).toHaveCount(0);
  await expect(page.getByTestId('dashboard-ledger')).toHaveCount(0);
  await expect(page.getByTestId('echart')).toHaveCount(1);

  expect(errors).toEqual([]);
});

test('C19：全部图表关闭时展示空态', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAs(page);

  await page.route('**/api/v1/c/team/dashboard', async (route) => {
    await route.fulfill({
      status: 200,
      json: {
        code: 0,
        message: 'success',
        data: {
          ...DASHBOARD_FIXTURE,
          charts: {
            members: true,
            positions: false,
            goals: false,
            monthlyGoals: false,
            registrations: false,
            regions: false,
            ledger: false,
          },
        },
      },
    });
  });

  await page.goto('/dashboard');
  await expect(page.getByTestId('dashboard-empty')).toContainText('管理员暂未开放看板图表');
  await expect(page.getByTestId('dashboard-members')).toContainText('12 人');
  await expect(page.getByTestId('echart')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C19：人员统计关闭时隐藏卡片且不影响图表', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAs(page);

  await page.route('**/api/v1/c/team/dashboard', async (route) => {
    await route.fulfill({
      status: 200,
      json: {
        code: 0,
        message: 'success',
        data: {
          ...DASHBOARD_FIXTURE,
          charts: {
            members: false,
            positions: true,
            goals: true,
            monthlyGoals: false,
            registrations: false,
            regions: false,
            ledger: false,
          },
        },
      },
    });
  });

  await page.goto('/dashboard');
  await expect(page.getByTestId('dashboard-members')).toHaveCount(0);
  await expect(page.getByTestId('dashboard-positions')).toBeVisible();
  await expect(page.getByTestId('dashboard-goals')).toBeVisible();
  await expect(page.getByTestId('echart')).toHaveCount(2);
  await expect(page.getByTestId('dashboard-empty')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C19：7 项全部关闭时仅显示空态', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAs(page);

  await page.route('**/api/v1/c/team/dashboard', async (route) => {
    await route.fulfill({
      status: 200,
      json: {
        code: 0,
        message: 'success',
        data: {
          ...DASHBOARD_FIXTURE,
          charts: {
            members: false,
            positions: false,
            goals: false,
            monthlyGoals: false,
            registrations: false,
            regions: false,
            ledger: false,
          },
        },
      },
    });
  });

  await page.goto('/dashboard');
  await expect(page.getByTestId('dashboard-members')).toHaveCount(0);
  await expect(page.getByTestId('dashboard-empty')).toContainText('管理员暂未开放看板图表');
  await expect(page.getByTestId('echart')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C19：加载失败可重试并展示摘要', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAs(page);

  let calls = 0;
  await page.route('**/api/v1/c/team/dashboard', async (route) => {
    calls += 1;
    if (calls === 1) {
      await route.abort();
      return;
    }
    await route.fulfill({ status: 200, json: { code: 0, message: 'success', data: DASHBOARD_FIXTURE } });
  });

  await page.goto('/dashboard');
  await expect(page.getByText('球队看板加载失败，请稍后重试')).toBeVisible();
  await page.getByRole('button', { name: '重试' }).click();

  await expect(page.getByTestId('dashboard-goals')).toContainText('进球 4 · 助攻 3');
  await expect(page.getByTestId('dashboard-monthly-goals')).toContainText('进球 4 · 助攻 2');
  await expect(page.getByTestId('dashboard-registrations')).toContainText('正式 10 / 外挂 2');
  await expect(page.getByTestId('dashboard-ledger')).toContainText('¥1,200.00');
  await expect(page.getByTestId('echart')).toHaveCount(6);
  // 首次请求为主动 abort，浏览器会记录 ERR_FAILED；只断言没有其它脚本错误。
  expect(errors.filter((message) => !message.includes('ERR_FAILED'))).toEqual([]);
});
