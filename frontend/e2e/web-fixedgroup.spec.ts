import { expect, test, type Page, type Route } from '@playwright/test';

import { collectConsoleErrors, loginAs } from './support';

interface FixedMemberFixture {
  playerId: number;
  name: string;
  jersey: number | null;
  position: number | null;
  positionLabel: string | null;
  secondaryPosition: number | null;
  thirdPosition: number | null;
  avatarUrl: string | null;
  rankNo: number;
  attendancePresent: number;
  attendanceTotal: number;
  attendanceRate: number;
  star: number;
  winRate: number | null;
  goals: number;
  assists: number;
}

function member(
  playerId: number,
  name: string,
  position: number,
  rankNo: number,
  overrides: Partial<FixedMemberFixture> = {},
): FixedMemberFixture {
  return {
    playerId,
    name,
    jersey: 20 + rankNo,
    position,
    positionLabel: ['门将', '后卫', '中场', '前锋'][position] ?? '—',
    secondaryPosition: (position + 1) % 4,
    thirdPosition: (position + 2) % 4,
    avatarUrl: null,
    rankNo,
    attendancePresent: 8,
    attendanceTotal: 10,
    attendanceRate: 0.8,
    star: 4,
    winRate: 0.6,
    goals: 2,
    assists: 1,
    ...overrides,
  };
}

const PUBLISHED_FIXED_GROUPS = {
  quarter: '2027Q1',
  publishedAt: '2026-12-15T09:30:00+08:00',
  statsWindow: { start: '2026-10-01', end: '2026-12-15' },
  groups: [
    {
      id: 11,
      groupNo: 1,
      name: '一组',
      members: [
        member(1001, '测试门将01', 0, 1, { attendanceRate: 1, star: 4 }),
        member(1003, '测试后卫02', 1, 2, { winRate: 0.5 }),
        member(1006, '测试中场01', 2, 3),
        member(1011, '测试前锋01', 3, 4, { star: 5, winRate: null }),
      ],
    },
    {
      id: 12,
      groupNo: 2,
      name: '二组',
      members: [
        member(1004, '测试后卫03', 1, 5),
        member(1007, '测试中场02', 2, 6),
        member(1009, '测试中场04', 2, 7),
        member(1012, '测试中场05', 2, 8),
      ],
    },
  ],
  pool: [member(1015, '测试中场06', 2, 33, { winRate: null })],
};

async function loginPlayer(page: Page): Promise<void> {
  await loginAs(page, '13910000002', 'Passw0rd!');
}

test('C17 固定小组：访客与待审核/外挂可见性', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.goto('/fixed-groups');
  await expect(page.getByTestId('fixed-group-guest')).toBeVisible();
  await expect(page.getByText('登录后查看固定小组')).toBeVisible();

  // 外挂球员（1016）没有 fixedgroup:view:any，按 02 §2.3 不可见。
  await loginAs(page, '13910000016', 'Passw0rd!');
  await page.goto('/fixed-groups');
  await expect(page.getByTestId('fixed-group-blocked')).toBeVisible();
  await expect(page.getByText('季度固定小组仅正式球员与管理员可见')).toBeVisible();

  expect(errors).toEqual([]);
});

test('C17 固定小组：渲染已公示分组、覆盖告警与机动池', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route(
    (url) => url.pathname === '/api/v1/c/fixed-groups/current',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: PUBLISHED_FIXED_GROUPS }),
      }),
  );

  await loginPlayer(page);
  await page.goto('/fixed-groups');

  await expect(page.getByRole('heading', { name: '季度固定小组' })).toBeVisible();
  await expect(page.getByText('2027Q1')).toBeVisible();
  await expect(
    page.getByText('统计窗口 2026-10-01 至 2026-12-15 · 统计为公示时快照'),
  ).toBeVisible();
  await expect(page.getByText('公示 2026/12/15 09:30')).toBeVisible();

  const groups = page.locator('.fixed-group');
  await expect(groups).toHaveCount(2);
  await expect(groups.nth(0)).toContainText('一组');
  await expect(groups.nth(0)).toContainText('门将');
  await expect(groups.nth(0)).toContainText('后卫');
  await expect(groups.nth(0)).toContainText('中场');
  await expect(groups.nth(0)).toContainText('前锋');
  await expect(groups.nth(1)).toContainText('二组');
  await expect(groups.nth(1).locator('.gap-badge')).toHaveText('缺少前锋');

  const keeper = groups.nth(0).locator('.fixed-member').filter({ hasText: '测试门将01' });
  await expect(keeper).toContainText('测试门将01');
  await expect(keeper).toContainText('#21 · 门将');
  await expect(keeper).toContainText('第1名');
  await expect(keeper).toContainText('出勤 100.0%');
  await expect(keeper).toContainText('胜率 60.0%');
  await expect(keeper).toContainText('进球+助攻 3');
  await expect(keeper.locator('.skill-stars')).toHaveAttribute('aria-label', /^星级 4\.00\/5$/);

  const forward = groups.nth(0).locator('.fixed-member').filter({ hasText: '测试前锋01' });
  await expect(forward).toContainText('胜率 —');
  await expect(forward.locator('.skill-stars')).toHaveAttribute('aria-label', /^星级 5\.00\/5$/);

  await expect(page.getByText('机动池').first()).toBeVisible();
  await expect(page.locator('.fixed-pool')).toContainText('1 人');
  await expect(page.locator('.fixed-pool')).toContainText('测试中场06');

  // C04 球队页入口与 C17 同口径（仅正式球员与管理员可见）。
  await page.goto('/team');
  await expect(page.getByRole('link', { name: '固定小组 →' })).toHaveAttribute(
    'href',
    '/fixed-groups',
  );

  expect(errors).toEqual([]);
});

test('C17 固定小组：未公示空态与加载失败重试', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  let calls = 0;
  await page.route(
    (url) => url.pathname === '/api/v1/c/fixed-groups/current',
    (route: Route) => {
      calls += 1;
      if (calls === 1) {
        return route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ code: 50001, message: '统计暂不可用', data: null }),
        });
      }
      return route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: PUBLISHED_FIXED_GROUPS }),
      });
    },
  );

  await loginPlayer(page);
  await page.goto('/fixed-groups');

  await expect(page.getByText('固定小组加载失败，请稍后重试')).toBeVisible();
  await page.getByRole('button', { name: '重试' }).click();
  await expect(page.getByText('2027Q1')).toBeVisible();
  expect(calls).toBe(2);

  // 未公示空态：同一路由后续返回 quarter=null。
  await page.unroute((url) => url.pathname === '/api/v1/c/fixed-groups/current');
  await page.route(
    (url) => url.pathname === '/api/v1/c/fixed-groups/current',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: { quarter: null, publishedAt: null, statsWindow: null, groups: [], pool: [] },
        }),
      }),
  );
  await page.reload();
  await expect(page.getByText('本季度分组尚未公示')).toBeVisible();

  expect(errors).toEqual([]);
});

test('C03 比赛详情：策略 2 展示侧别固定组与自动补位来源', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches/1001/grouping',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            teams: {
              A: [
                { playerId: 1001, name: '测试门将01', jersey: 21, position: 0, finalScore: 4 },
                { playerId: 1006, name: '测试中场01', jersey: 26, position: 2, finalScore: 4 },
              ],
              B: [
                { playerId: 1003, name: '测试后卫02', jersey: 23, position: 1, finalScore: 3 },
                { playerId: 1011, name: '测试前锋01', jersey: 31, position: 3, finalScore: 5 },
                { playerId: 1015, name: '测试中场06', jersey: 35, position: 2, finalScore: 2 },
              ],
            },
            diff: 1,
            warnings: ['已从机动池自动补位 1 人'],
            savedAt: null,
            strategy: 2,
            strategyLabel: '按固定小组',
            fixedGroups: {
              A: [
                { id: 11, groupNo: 1, name: '一组' },
                { id: 15, groupNo: 5, name: '五组' },
              ],
              B: [
                { id: 12, groupNo: 2, name: '二组' },
                { id: 16, groupNo: 6, name: '六组' },
              ],
            },
            fills: [
              {
                playerId: 1015,
                name: '测试中场06',
                position: 2,
                positionLabel: '中场',
                groupNo: 'B',
                reason: 'POSITION_MATCH',
              },
            ],
          },
        }),
      }),
  );

  await loginPlayer(page);
  await page.goto('/matches/1001');
  await page.getByRole('button', { name: '分组' }).click();

  await expect(page.getByText('策略：按固定小组')).toBeVisible();
  await expect(page.locator('.grouping-fixed-side')).toHaveText([
    'A = 一组 + 五组',
    'B = 二组 + 六组',
  ]);
  const fills = page.locator('.grouping-fills');
  await expect(fills).toContainText('自动补位（机动池）');
  await expect(fills).toContainText('B：测试中场06（中场 · 位置补位）');
  await expect(page.locator('.grouping-column')).toHaveCount(2);

  expect(errors).toEqual([]);
});
