import { expect, test, type Locator, type Page } from '@playwright/test';

import { collectConsoleErrors } from './support';

async function loginAdmin(page: Page): Promise<void> {
  await page.goto('/admin/login');
  await page.getByPlaceholder('请输入手机号').fill('13910000001');
  await page.getByPlaceholder('请输入密码').fill('Passw0rd!');
  await page.getByRole('button', { name: '登录' }).click();
  await expect(page).toHaveURL(/\/admin\/matches$/);
}

async function openFixedGroups(page: Page): Promise<void> {
  await page.getByRole('menuitem', { name: '固定小组' }).click();
  await expect(page).toHaveURL(/\/admin\/fixed-groups$/);
  await expect(page.getByRole('heading', { name: '固定小组', level: 2 })).toBeVisible();
}

/** 下一自然季度（Asia/Shanghai 墙钟）；与 B16「生成下一季度草稿」的目标一致。 */
function nextNaturalQuarter(): string {
  const shanghai = new Date(Date.now() + 8 * 60 * 60 * 1000);
  const year = shanghai.getUTCFullYear();
  const quarter = Math.floor(shanghai.getUTCMonth() / 3) + 1;
  return quarter === 4 ? `${year + 1}Q1` : `${year}Q${quarter + 1}`;
}

async function confirmMessageBox(page: Page, name: string): Promise<void> {
  const box = page.locator('.el-message-box');
  await expect(box).toBeVisible();
  await box.getByRole('button', { name }).click();
}

/** 打开一个周期详情：优先草稿（可继续公示），否则已公示。返回抽屉标题。 */
async function openCycle(page: Page): Promise<string> {
  const draft = page.locator('.el-table__row').filter({ hasText: '草稿' }).first();
  const published = page.locator('.el-table__row').filter({ hasText: '已公示' }).first();
  if ((await draft.count()) > 0) {
    await draft.getByRole('button', { name: '编辑草稿' }).click();
  } else if ((await published.count()) > 0) {
    await published.getByRole('button', { name: '查看' }).click();
  } else {
    await page.getByRole('button', { name: '生成下一季度草稿' }).click();
    await confirmMessageBox(page, '生成');
    await expect(page.getByText('已生成草稿')).toBeVisible();
  }
  const drawer = page.locator('.el-drawer:not(.admin-nav-drawer)');
  await expect(drawer).toBeVisible();
  const title = drawer.getByRole('heading', { level: 2 }).first();
  await expect(title).toHaveText(/草稿|已公示/);
  return title.innerText();
}

/** Element Plus 下拉在动画中会有多个 popper，键盘选择比点选项更稳定。 */
async function chooseElOption(select: Locator, page: Page): Promise<void> {
  await select.click();
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
}

test('B 端：B16 生成草稿 → 公示 → 等额互换与错误分支', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await loginAdmin(page);
  await openFixedGroups(page);

  for (const column of ['季度', '状态', '统计窗口', '创建人', '生成时间', '公示时间', '操作']) {
    await expect(page.getByRole('columnheader', { name: column })).toBeVisible();
  }
  await expect(page.getByRole('button', { name: '生成下一季度草稿' })).toBeVisible();

  const drawer = page.locator('.el-drawer:not(.admin-nav-drawer)');
  let title = await openCycle(page);
  const cycleRow = page.locator('.el-table__row').filter({ hasText: title.split(' · ')[0] });
  await expect(cycleRow).toContainText('测试门将01');

  if (!title.includes('已公示')) {
    // 草稿：统计快照、warnings 与 seed/指纹可见后公示。
    await expect(drawer.getByRole('heading', { name: '统计快照' })).toBeVisible();
    await expect(drawer).toContainText('随机种子');
    await expect(drawer).toContainText('名单指纹');
    await drawer.getByRole('button', { name: '公示' }).click();
    await confirmMessageBox(page, '公示');
    // P-283 后第二/第三位置未齐仅作为生成提醒，不再阻断公示。
    await expect(page.getByText('已公示，已通知正式球员与管理员')).toBeVisible();
    await expect(drawer.getByRole('heading', { level: 2 }).first()).toContainText('已公示');
    title = await drawer.getByRole('heading', { level: 2 }).first().innerText();
  }

  // 已公示：组对历史与等额互换入口。
  await expect(drawer.getByRole('button', { name: '等额互换' })).toBeVisible();
  await drawer.getByRole('button', { name: '组对历史' }).click();
  const pairings = page.locator('.el-dialog').filter({ hasText: '组对历史' });
  await expect(pairings).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(pairings).toBeHidden();

  await drawer.getByRole('button', { name: '等额互换' }).click();
  const swap = page.locator('.el-dialog').filter({ hasText: '等额互换' });
  await expect(swap).toBeVisible();

  // 错误分支：未选择球员直接提交。
  await swap.getByRole('button', { name: '确认互换' }).click();
  await expect(swap.getByText('请选择换出与换入的固定组及球员')).toBeVisible();

  // 默认换出/换入为两个不同固定组；各选第一名球员完成互换。
  await chooseElOption(
    swap.getByRole('group', { name: '换出' }).locator('.el-select').nth(1),
    page,
  );
  await chooseElOption(
    swap.getByRole('group', { name: '换入' }).locator('.el-select').nth(1),
    page,
  );
  await swap.getByRole('button', { name: '确认互换' }).click();
  await expect(page.getByText('已互换并留痕')).toBeVisible();
  await expect(swap).toBeHidden();

  // 错误分支：再次生成已公示的下一自然季度 → 40923。
  if (title.startsWith(nextNaturalQuarter())) {
    await page.locator('.el-drawer__close-btn').click();
    await expect(drawer).toBeHidden();
    await page.getByRole('button', { name: '生成下一季度草稿' }).click();
    await confirmMessageBox(page, '生成');
    await expect(page.getByText(/已公示，不能重新生成/)).toBeVisible();
  }

  // 40923 是预期的业务拒绝，浏览器会记录一条资源加载错误，其余 console error 仍需为零。
  expect(errors.filter((message) => !message.includes('status of 409'))).toEqual([]);
});

const FIXED_GROUP_DETAIL = {
  id: 501,
  quarter: '2027Q1',
  status: 1,
  statusLabel: '已公示',
  publishedAt: '2026-12-15T09:30:00+08:00',
  generatedAt: '2026-12-15T00:00:00+08:00',
  statsWindow: { start: '2026-10-01', end: '2026-12-15' },
  seed: 20261215,
  rosterFingerprint: 'e2e-fixed-group',
  warnings: [],
  groups: ['一组', '二组', '三组', '四组', '五组', '六组', '七组', '八组'].map((name, index) => ({
    id: 11 + index,
    groupNo: index + 1,
    name,
    members: [
      {
        playerId: 1001 + index,
        name: `固定成员${index + 1}`,
        jersey: 20 + index,
        position: index % 4,
        positionLabel: ['门将', '后卫', '中场', '前锋'][index % 4],
        secondaryPosition: (index + 1) % 4,
        thirdPosition: (index + 2) % 4,
        avatarUrl: null,
        rankNo: index + 1,
        attendancePresent: 8,
        attendanceTotal: 10,
        attendanceRate: 0.8,
        star: 4,
        winRate: 0.5,
        goals: 1,
        assists: 1,
      },
    ],
  })),
  pool: [],
};

/** B06 策略 2 的固定小组读接口与生成接口 mock；`capture` 接收生成请求体。 */
async function mockB06Apis(
  page: Page,
  capture: (body: Record<string, unknown>) => void = () => {},
): Promise<void> {
  await page.route(
    (url) =>
      url.pathname === '/api/v1/b/fixed-groups/cycles' && url.searchParams.get('status') === '1',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            items: [
              {
                id: 501,
                quarter: '2027Q1',
                status: 1,
                statusLabel: '已公示',
                statsWindow: { start: '2026-10-01', end: '2026-12-15' },
                publishedAt: '2026-12-15T09:30:00+08:00',
                generatedAt: '2026-12-15T00:00:00+08:00',
                generatedBy: 1,
                generatedByName: '管理员',
              },
            ],
            page: 1,
            pageSize: 1,
            total: 1,
          },
        }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/b/fixed-groups/cycles/501',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: FIXED_GROUP_DETAIL }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/b/fixed-groups/cycles/501/pairings',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            items: [
              {
                matchId: 1001,
                matchTitle: '锁定队内赛',
                startAt: '2026-12-01T20:00:00+08:00',
                sideA: [1, 5],
                sideB: [2, 6],
              },
            ],
          },
        }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/b/matches/1001/grouping/generate',
    async (route) => {
      capture(route.request().postDataJSON() as Record<string, unknown>);
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            grouping: {
              teams: {
                A: [
                  { playerId: 1001, name: '测试门将01', jersey: 21, position: 0, finalScore: 4 },
                  { playerId: 1006, name: '测试中场01', jersey: 26, position: 2, finalScore: 4 },
                ],
                B: [
                  { playerId: 1003, name: '测试后卫02', jersey: 23, position: 1, finalScore: 3 },
                  { playerId: 1011, name: '测试前锋01', jersey: 31, position: 3, finalScore: 5 },
                  { playerId: 1015, name: '补位球员', jersey: 35, position: 3, finalScore: 2 },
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
                  name: '补位球员',
                  position: 3,
                  positionLabel: '前锋',
                  groupNo: 'A',
                  reason: 'POSITION_MATCH',
                },
              ],
              scores: { A: 8, B: 10, diff: 1 },
              rosterFingerprint: 'e2e-grouping',
              generatedAt: '2026-12-15T00:00:00+08:00',
              ungroupedPlayerIds: [],
              rosterDiff: { changed: false, addedPlayerIds: [], removedPlayerIds: [] },
            },
          },
        }),
      });
    },
  );
}

test('B 端：B06 策略 2 选组 → 生成 → 补位展示', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  let generateBody: Record<string, unknown> | null = null;
  await mockB06Apis(page, (body) => {
    generateBody = body;
  });

  await loginAdmin(page);
  await page.goto('/admin/grouping?match=1001');
  await expect(page.getByText('队内分组')).toBeVisible();

  // 规则说明弹窗：三张策略卡片。
  await page.getByRole('button', { name: '规则说明' }).click();
  const rules = page.locator('.el-dialog').filter({ hasText: '分组规则说明' });
  await expect(rules.locator('.rule-card')).toHaveCount(3);
  await expect(rules.getByRole('heading', { name: '按固定小组' })).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(rules).toBeHidden();

  await page.locator('.strategy-select').click();
  await page.getByRole('option', { name: '按固定小组' }).click();

  const panel = page.locator('.fixed-group-panel');
  await expect(panel).toBeVisible();
  await expect(panel).toContainText('2027Q1');

  const sideA = page.locator('.fixed-side').nth(0);
  const sideB = page.locator('.fixed-side').nth(1);
  for (const name of ['一组', '五组']) {
    await sideA.locator('.el-checkbox').filter({ hasText: name }).click();
  }
  for (const name of ['二组', '六组']) {
    await sideB.locator('.el-checkbox').filter({ hasText: name }).click();
  }
  await expect(panel).toContainText('A = 一组 + 五组；B = 二组 + 六组');
  await expect(panel).toContainText('已搭配 1 次');

  await page
    .locator('.toolbar')
    .getByRole('button', { name: /生成分组|重新生成/ })
    .click();
  const overwrite = page.locator('.el-message-box');
  if (await overwrite.isVisible().catch(() => false)) {
    await overwrite.getByRole('button', { name: /重新生成|确定/ }).click();
  }

  await expect(page.locator('.fixed-result')).toBeVisible();
  await expect.poll(() => generateBody).not.toBeNull();
  expect(generateBody).toMatchObject({
    strategy: 2,
    fixedGroups: { A: [11, 15], B: [12, 16] },
  });

  const result = page.locator('.fixed-result');
  await expect(result).toContainText('A = 一组 + 五组');
  await expect(result).toContainText('B = 二组 + 六组');
  await expect(result).toContainText('组对历史：已搭配 1 次');
  await expect(result).toContainText('A：补位球员（前锋 · 位置补位）');

  expect(errors).toEqual([]);
});

test('B 端：B06 策略 2 每队可选 1–4 组且上限截断', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  let generateBody: Record<string, unknown> | null = null;
  await mockB06Apis(page, (body) => {
    generateBody = body;
  });

  await loginAdmin(page);
  await page.goto('/admin/grouping?match=1001');
  await expect(page.getByText('队内分组')).toBeVisible();

  await page.locator('.strategy-select').click();
  await page.getByRole('option', { name: '按固定小组' }).click();

  const panel = page.locator('.fixed-group-panel');
  const sideA = page.locator('.fixed-side').nth(0);
  const sideB = page.locator('.fixed-side').nth(1);
  for (const name of ['一组', '二组', '三组', '四组']) {
    await sideA.locator('.el-checkbox').filter({ hasText: name }).click();
  }
  // 第 5 组触发上限提示，勾选回退为 4 组。
  await sideA.locator('.el-checkbox').filter({ hasText: '七组' }).click();
  await expect(page.getByText('每队最多选择 4 个固定组')).toBeVisible();
  for (const name of ['五组', '六组', '七组', '八组']) {
    await sideB.locator('.el-checkbox').filter({ hasText: name }).click();
  }
  await expect(panel).toContainText(
    'A = 一组 + 二组 + 三组 + 四组；B = 五组 + 六组 + 七组 + 八组',
  );
  await expect(panel).toContainText('较少搭配');

  await page
    .locator('.toolbar')
    .getByRole('button', { name: /生成分组|重新生成/ })
    .click();
  const overwrite = page.locator('.el-message-box');
  if (await overwrite.isVisible().catch(() => false)) {
    await overwrite.getByRole('button', { name: /重新生成|确定/ }).click();
  }
  await expect.poll(() => generateBody).not.toBeNull();
  expect(generateBody).toMatchObject({
    strategy: 2,
    fixedGroups: { A: [11, 12, 13, 14], B: [15, 16, 17, 18] },
  });

  expect(errors).toEqual([]);
});

test('B 端：B16 二级/三级位置缺失仅提醒且不阻断公示', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const draft = {
    ...FIXED_GROUP_DETAIL,
    id: 502,
    quarter: '2028Q1',
    status: 0,
    statusLabel: 'DRAFT',
    publishedAt: null,
    warnings: ['三级位置未齐：固定成员1'],
    groups: FIXED_GROUP_DETAIL.groups.slice(0, 2).map((group, index) =>
      index === 0
        ? {
            ...group,
            members: group.members.map((member, memberIndex) =>
              memberIndex === 0 ? { ...member, thirdPosition: null } : member,
            ),
          }
        : group,
    ),
  };
  await page.route(
    (url) => url.pathname === '/api/v1/b/fixed-groups/cycles',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            items: [
              {
                id: 502,
                quarter: '2028Q1',
                status: 0,
                statusLabel: 'DRAFT',
                statsWindow: { start: '2026-10-01', end: '2026-12-15' },
                publishedAt: null,
                generatedAt: '2026-12-15T00:00:00+08:00',
                generatedBy: null,
                generatedByName: null,
              },
            ],
            page: 1,
            pageSize: 10,
            total: 1,
          },
        }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/b/fixed-groups/cycles/502',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: draft }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/b/fixed-groups/cycles/502/pairings',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 0, message: 'ok', data: { items: [] } }),
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/b/fixed-groups/cycles/502/publish',
    (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: {
            ...draft,
            status: 1,
            statusLabel: 'PUBLISHED',
            publishedAt: '2026-12-15T09:30:00+08:00',
          },
        }),
      }),
  );

  await loginAdmin(page);
  await openFixedGroups(page);
  await page
    .locator('.el-table__row')
    .filter({ hasText: '2028Q1' })
    .getByRole('button', { name: '编辑草稿' })
    .click();
  const drawer = page.locator('.el-drawer:not(.admin-nav-drawer)');
  await expect(drawer.getByRole('heading', { name: '2028Q1 · 草稿' })).toBeVisible();
  await expect(drawer).toContainText('三级位置未齐：固定成员1');
  await drawer.getByRole('button', { name: '公示' }).click();

  const confirm = page.locator('.el-message-box').filter({ hasText: '公示固定小组' });
  await expect(confirm).toBeVisible();
  await expect(page.getByText('无法公示')).toHaveCount(0);
  await confirm.getByRole('button', { name: '公示' }).click();
  await expect(page.getByText('已公示，已通知正式球员与管理员')).toBeVisible();
  await expect(drawer.getByRole('heading', { level: 2 }).first()).toContainText('已公示');

  expect(errors).toEqual([]);
});
