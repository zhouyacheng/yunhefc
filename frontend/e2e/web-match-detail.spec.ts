import { expect, test, type Page } from '@playwright/test';

import { collectConsoleErrors, loginAs } from './support';

interface RosterResponse {
  data: {
    items: Array<{ id: number; player: { id: number } }>;
  };
}

function queueNumbers(text: string): { confirmed: number; capacity: number } {
  const match = /(\d+)\s*\/\s*(\d+)/.exec(text);
  return {
    confirmed: Number(match?.[1] ?? 0),
    capacity: Number(match?.[2] ?? 0),
  };
}

/** 未来某天上海墙钟（Asia/Shanghai），用于 datetime-local 填写。 */
function shanghaiDayTime(daysAhead: number, hour: number): string {
  const day = new Date(Date.now() + daysAhead * 24 * 60 * 60 * 1000 + 8 * 60 * 60 * 1000);
  const year = day.getUTCFullYear();
  const month = String(day.getUTCMonth() + 1).padStart(2, '0');
  const date = String(day.getUTCDate()).padStart(2, '0');
  return `${year}-${month}-${date}T${String(hour).padStart(2, '0')}:00`;
}

async function chooseStatus(page: Page, matchId: number, value: string): Promise<{ ok: boolean }> {
  const select = page.getByTestId('status-select');
  const responsePromise = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === `/api/v1/c/matches/${matchId}/status` &&
      response.request().method() === 'POST',
  );
  await select.selectOption(value);
  const response = await responsePromise;
  expect(response.request().headers()['idempotency-key']).toBeTruthy();
  return { ok: response.ok() };
}

async function expectGroupingRulesLink(page: Page): Promise<void> {
  await expect(
    page.locator('.grouping-summary .card-head a[href="/grouping-rules"]'),
  ).toBeVisible();
}

function trackApiPaths(page: Page): string[] {
  const paths: string[] = [];
  page.on('request', (request) => {
    const url = new URL(request.url());
    if (url.pathname.startsWith('/api/v1/c/')) {
      paths.push(url.pathname);
    }
  });
  return paths;
}

const lineup1001Data = {
  side: 0,
  formation: {
    id: 1,
    name: '测试阵型',
    isPreset: true,
    slots: [
      { slotKey: 'GK', role: 0, roleLabel: 'GOALKEEPER', x: 50, y: 90 },
      { slotKey: 'ST', role: 3, roleLabel: 'FORWARD', x: 50, y: 20 },
    ],
  },
  starters: [
    {
      slotKey: 'GK',
      player: { id: 1001, name: '测试门将01', jersey: 21, position: 0 },
    },
    {
      slotKey: 'ST',
      player: { id: 1016, name: '测试外挂01', jersey: 36, position: 3 },
    },
  ],
  bench: [
    { id: 1002, name: '测试后卫01', jersey: 22, position: 1 },
    { id: 1017, name: '测试外挂02', jersey: 37, position: 2 },
  ],
};

async function mockLineup1001(page: Page): Promise<void> {
  await page.route('**/api/v1/c/matches/1001/lineups/0', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ code: 0, message: 'ok', data: lineup1001Data, requestId: 'test' }),
    });
  });
}

async function mockGrouping1001(page: Page, data: Record<string, unknown>): Promise<void> {
  await page.route('**/api/v1/c/matches/1001/grouping', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ code: 0, message: 'ok', requestId: 'test', data }),
    });
  });
}

const groupingTeams1001 = {
  A: [
    {
      playerId: 1001,
      name: '测试门将01',
      jersey: 21,
      position: 0,
      finalScore: 4,
      captain: false,
    },
  ],
  B: [
    {
      playerId: 1002,
      name: '测试后卫01',
      jersey: 22,
      position: 1,
      finalScore: 3,
      captain: false,
    },
  ],
};

test('C03 访客：登录引导且不探测会话', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const paths = trackApiPaths(page);

  await page.goto('/matches/1005');

  await expect(page.getByTestId('registration-card')).toContainText('登录后可报名与签到');
  await expect(page.getByText('登录后查看名单与考勤')).toBeVisible();
  await expect(page.getByTestId('match-hero-meta')).toContainText('报名截止');
  await expect(page.getByTestId('match-hero-meta')).toContainText('报名锁定');
  await expect(page.getByTestId('match-hero-meta')).toContainText('聚龙足球场');
  await expect(page.getByTestId('signup-button')).toHaveCount(0);
  await expect(page.getByTestId('cancel-registration')).toHaveCount(0);

  expect(paths).not.toContain('/api/v1/c/me');
  expect(paths).not.toContain('/api/v1/c/matches/1005/registrations');
  expect(paths).not.toContain('/api/v1/c/matches/1005/registrations/me');
  expect(paths).not.toContain('/api/v1/c/matches/1005/attendance');
  expect(errors).toEqual([]);
});

test('C03 待审核：只读且不请求全队名单', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const paths = trackApiPaths(page);

  await loginAs(page, '13910000021', 'Passw0rd!');
  await page.goto('/matches/1005');

  await expect(page.getByTestId('pending-banner')).toBeVisible();
  await expect(page.getByTestId('signup-button')).toHaveCount(0);
  await expect(page.getByTestId('cancel-registration')).toHaveCount(0);
  await expect(page.getByTestId('invite-button')).toHaveCount(0);
  await expect(page.getByText('账号待审核，暂不可查看全队名单。')).toBeVisible();

  expect(paths).not.toContain('/api/v1/c/matches/1005/registrations');
  expect(paths).not.toContain('/api/v1/c/matches/1005/registrations/me');
  expect(paths).not.toContain('/api/v1/c/matches/1005/attendance');
  expect(errors).toEqual([]);
});

test('C03 外挂：只读查看全队名单与考勤', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const paths = trackApiPaths(page);

  await loginAs(page, '13910000016', 'Passw0rd!');
  await page.goto('/matches/1002');

  await expect(page.getByTestId('registration-status')).toContainText('已确认');
  await expect(page.locator('.attendance-status')).toContainText('正常');
  await expect(page.locator('.attendance-status')).toContainText('自助签到');
  // P-196：外挂具备 attendance:view:any，可只读查看全队名单与考勤
  await expect(page.getByTestId('roster-formal')).toContainText('测试门将01');
  await expect(page.getByTestId('roster-guest')).toContainText('测试外挂01');
  await expect(page.getByText('无全队查看权限，仅显示本人报名。')).toHaveCount(0);
  // 只读：不出现邀请与管理入口
  await expect(page.getByTestId('invite-button')).toHaveCount(0);
  await expect(page.getByTestId('roster-admin-link')).toHaveCount(0);

  expect(paths).toContain('/api/v1/c/matches/1002/registrations');
  expect(paths).toContain('/api/v1/c/matches/1002/attendance');
  expect(errors).toEqual([]);
});

test('C03 作废场次：横幅、历史条数与操作隐藏', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.route('**/api/v1/c/matches/1005', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    const response = await route.fetch();
    const body = (await response.json()) as {
      data: Record<string, unknown>;
    };
    body.data = {
      ...body.data,
      status: 6,
      statusLabel: 'CANCELLED',
      confirmedCount: 12,
      guestCount: 2,
      waitlistCount: 1,
    };
    await route.fulfill({ response, json: body });
  });

  await page.goto('/matches/1005');

  await expect(page.getByTestId('cancelled-banner')).toContainText('报名作废');
  await expect(page.getByTestId('cancelled-history')).toContainText('正式 12');
  await expect(page.getByTestId('cancelled-history')).toContainText('外挂 2');
  await expect(page.getByTestId('cancelled-history')).toContainText('候补 1');
  await expect(page.getByTestId('signup-button')).toHaveCount(0);
  await expect(page.getByTestId('cancel-registration')).toHaveCount(0);
  await expect(page.getByTestId('check-in-button')).toHaveCount(0);
  await expect(page.getByTestId('roster-row')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 正式球员：报名、邀请一次性链接、取消并真实递补', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'clipboard', {
      value: {
        writeText: async (text: string) => {
          (window as unknown as { __copied?: string }).__copied = text;
        },
      },
      configurable: true,
    });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1005');

  const formal = page.getByTestId('queue-formal');
  const initialFormal = queueNumbers(await formal.innerText());

  const signupResponse = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005/registrations' &&
      response.request().method() === 'POST',
  );
  await page.getByTestId('signup-button').click();
  const signup = await signupResponse;
  expect(signup.request().headers()['idempotency-key']).toBeTruthy();
  await expect(page.getByTestId('registration-status')).toContainText('已确认');
  await expect
    .poll(async () => queueNumbers(await formal.innerText()).confirmed)
    .toBe(initialFormal.confirmed + 1);

  await expect(page.getByTestId('invite-button')).toBeVisible();
  await page.getByTestId('invite-button').click();
  await expect(page.getByTestId('invite-days')).toHaveValue('7');
  await expect(page.getByTestId('invite-max-uses')).toHaveValue('');

  const inviteResponse = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005/invites' &&
      response.request().method() === 'POST',
  );
  await page.getByTestId('invite-submit').click();
  const invite = await inviteResponse;
  expect(invite.request().headers()['idempotency-key']).toBeTruthy();
  expect(invite.request().postDataJSON()).toEqual({ expiresInDays: 7 });
  const inviteBody = (await invite.json()) as { data: { inviteUrl: string } };
  expect(inviteBody.data.inviteUrl).toMatch(/\/invite\/[0-9a-f]{32}$/);
  await expect(page.getByTestId('invite-link')).toHaveValue(inviteBody.data.inviteUrl);

  await page.getByTestId('invite-copy').click();
  expect(await page.evaluate(() => (window as unknown as { __copied?: string }).__copied)).toBe(
    inviteBody.data.inviteUrl,
  );
  await page.getByTestId('invite-close').click();
  await expect(page.getByTestId('invite-link')).toHaveCount(0);

  const cancelResponse = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005/registrations/me' &&
      response.request().method() === 'DELETE',
  );
  await page.getByTestId('cancel-registration').click();
  const cancel = await cancelResponse;
  expect(cancel.request().headers()['idempotency-key']).toBeTruthy();

  await expect(page.getByTestId('action-message')).toContainText('测试前锋01 已递补为正式报名');
  await expect(page.getByTestId('roster-formal')).toContainText('测试前锋01');
  await expect(page.getByTestId('roster-waitlist')).not.toContainText('候补第');
  await expect
    .poll(async () => queueNumbers(await formal.innerText()).confirmed)
    .toBe(initialFormal.confirmed + 1);
  expect(errors).toEqual([]);
});

test('C03 名单与考勤：分段、候补顺序与左连接', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1002');

  const formal = page.getByTestId('roster-formal');
  await expect(formal.getByTestId('roster-row')).toHaveCount(10);
  const keeper = formal.locator('[data-player-id="1001"]');
  await expect(keeper.getByTestId('roster-attendance')).toContainText('正常');
  await expect(keeper.getByTestId('roster-attendance')).toContainText('自助签到');
  const absent = formal.locator('[data-player-id="1009"]');
  await expect(absent.getByTestId('roster-attendance')).toContainText('缺勤');
  await expect(absent.getByTestId('roster-attendance')).toContainText('系统');

  const waitlist = page.getByTestId('roster-waitlist');
  await expect(waitlist.getByTestId('roster-row')).toHaveCount(1);
  await expect(waitlist).toContainText('测试前锋01');
  await expect(waitlist).toContainText('候补第 1 顺位');

  const guest = page.getByTestId('roster-guest');
  await expect(guest.getByTestId('roster-row')).toHaveCount(2);
  await expect(page.locator('[data-player-id="1020"]')).toHaveCount(0);

  await page.goto('/matches/1001');
  await expect(page.getByTestId('roster-formal').getByTestId('roster-row')).toHaveCount(15);
  await expect(page.getByTestId('roster-guest').getByTestId('roster-row')).toHaveCount(4);
  await expect(page.getByTestId('roster-formal')).toContainText('未记录');
  await expect(page.getByTestId('roster-waitlist').getByTestId('roster-row')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 名单与考勤：正式球员行跳转球员个人比赛数据页，外挂行不跳转', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1002');

  const keeper = page.getByTestId('roster-formal').locator('[data-player-id="1001"]');
  await expect(keeper).toHaveAttribute('href', /\/team\/1001(\?season=\d{4})?$/);
  await expect(keeper).toHaveAttribute('aria-label', '测试门将01 的比赛数据');

  const waitlistRows = page.getByTestId('roster-waitlist').getByTestId('roster-row');
  if ((await waitlistRows.count()) > 0) {
    await expect(waitlistRows.first()).toHaveAttribute('href', /\/team\/\d+(\?season=\d{4})?$/);
  }

  const guestRow = page.getByTestId('roster-guest').getByTestId('roster-row').first();
  await expect(guestRow).toHaveJSProperty('tagName', 'DIV');

  await keeper.click();
  await expect(page).toHaveURL(/\/team\/1001(\?season=\d{4})?$/);
  expect(errors).toEqual([]);
});

test('C03 阵容与分组：正式球员跳转球员个人比赛数据页，外挂不跳转', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.route('**/api/v1/c/matches/1001/lineups/0', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: {
          side: 0,
          formation: {
            id: 1,
            name: '测试阵型',
            isPreset: true,
            slots: [
              { slotKey: 'GK', role: 0, roleLabel: 'GOALKEEPER', x: 50, y: 90 },
              { slotKey: 'ST', role: 3, roleLabel: 'FORWARD', x: 50, y: 20 },
            ],
          },
          starters: [
            {
              slotKey: 'GK',
              player: { id: 1001, name: '测试门将01', jersey: 21, position: 0 },
            },
            {
              slotKey: 'ST',
              player: { id: 1016, name: '测试外挂01', jersey: 36, position: 3 },
            },
          ],
          bench: [
            { id: 1002, name: '测试后卫01', jersey: 22, position: 1 },
            { id: 1017, name: '测试外挂02', jersey: 37, position: 2 },
          ],
        },
        requestId: 'test',
      }),
    });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await expect(page.getByTestId('roster-guest').getByTestId('roster-row').first()).toBeVisible();

  await page.getByRole('button', { name: '阵容' }).click();
  await expect(
    page.locator('.lineup-slot--link').filter({ hasText: '测试门将01' }),
  ).toHaveAttribute('href', /\/team\/1001(\?season=\d{4})?$/);
  await expect(
    page.locator('.lineup-slot--filled').filter({ hasText: '测试外挂01' }),
  ).toHaveJSProperty('tagName', 'SPAN');
  await expect(
    page.locator('.lineup-bench-item--link').filter({ hasText: '测试后卫01' }),
  ).toHaveAttribute('href', /\/team\/1002(\?season=\d{4})?$/);
  await expect(
    page.locator('.lineup-bench-item').filter({ hasText: '测试外挂02' }),
  ).toHaveJSProperty('tagName', 'SPAN');

  await page.getByRole('button', { name: '分组' }).click();
  await expectGroupingRulesLink(page);
  await expect(
    page.locator('.grouping-row--link').filter({ hasText: '测试门将01' }),
  ).toHaveAttribute('href', /\/team\/1001(\?season=\d{4})?$/);
  await expect(page.locator('.grouping-row').filter({ hasText: '测试外挂01' })).toHaveJSProperty(
    'tagName',
    'DIV',
  );
  expect(errors).toEqual([]);
});

test('C03 分组：未保存草稿按尚未生成展示', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await mockGrouping1001(page, {
    teams: groupingTeams1001,
    diff: 1,
    warnings: ['测试警告'],
    savedAt: null,
    strategy: 2,
    strategyLabel: 'FIXED_GROUPS',
    fixedGroups: { A: [{ id: 1, groupNo: 1, name: '一组' }], B: [] },
    fills: [
      {
        playerId: 1003,
        name: '补位',
        position: 2,
        positionLabel: '中场',
        groupNo: 'A',
        reason: '位置补位',
      },
    ],
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await page.getByRole('button', { name: '分组' }).click();
  await expectGroupingRulesLink(page);
  await expect(page.locator('.grouping-summary__status')).toHaveText('尚未生成');
  await expect(page.locator('.grouping-summary .stat-grid b')).toHaveText(['0.00', '0.00', '0.00']);
  await expect(page.locator('.grouping-fixed-side')).toHaveCount(0);
  await expect(page.locator('.grouping-panel')).toContainText('尚未生成分组');
  await expect(page.locator('.grouping-row')).toHaveCount(0);
  await expect(page.locator('.grouping-warning')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 分组：已保存结果展示状态、策略与总分明细', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await mockGrouping1001(page, {
    teams: groupingTeams1001,
    diff: 1,
    warnings: [],
    savedAt: '2026-12-06T12:00:00+08:00',
    strategy: 0,
    strategyLabel: 'STAR_BALANCED',
    fixedGroups: null,
    fills: null,
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await page.getByRole('button', { name: '分组' }).click();

  await expect(page.locator('.grouping-summary__status')).toContainText('已保存');
  await expect(page.locator('.grouping-summary__status')).toContainText('策略：按球员星级均衡');
  await expect(page.locator('.grouping-summary .stat-grid b')).toHaveText(['4.00', '3.00', '1.00']);
  await expect(page.locator('.grouping-row')).toHaveCount(2);
  await expect(page.locator('.grouping-panel')).toContainText('测试门将01');
  await expect(page.locator('.grouping-panel')).toContainText('测试后卫01');
  await expect(page.locator('.grouping-panel')).not.toContainText('尚未生成分组');
  expect(errors).toEqual([]);
});

test('C03 分组：已保存但无名单按尚未生成展示', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await mockGrouping1001(page, {
    teams: { A: [], B: [] },
    diff: 0,
    warnings: [],
    savedAt: '2026-12-06T12:00:00+08:00',
    strategy: 0,
    strategyLabel: 'STAR_BALANCED',
    fixedGroups: null,
    fills: null,
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await page.getByRole('button', { name: '分组' }).click();

  await expect(page.locator('.grouping-summary__status')).toHaveText('尚未生成');
  await expect(page.locator('.grouping-summary .stat-grid b')).toHaveText(['0.00', '0.00', '0.00']);
  await expect(page.locator('.grouping-panel')).toContainText('尚未生成分组');
  await expect(page.locator('.grouping-row')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 阵容：首发与替补按本场进球事件展示进球/助攻标识', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await mockLineup1001(page);

  await page.route('**/api/v1/c/matches/1001/events', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: {
          items: [
            {
              id: 9001,
              type: 0,
              team: 0,
              player: { id: 1001, name: '测试门将01', jersey: 21, position: 0 },
              assistPlayer: { id: 1002, name: '测试后卫01', jersey: 22, position: 1 },
              minute: 12,
              half: 0,
              penalty: false,
              updatedAt: '2026-01-01T00:00:00+08:00',
              version: 0,
            },
            {
              id: 9002,
              type: 0,
              team: 0,
              player: { id: 1001, name: '测试门将01', jersey: 21, position: 0 },
              minute: 80,
              half: 1,
              penalty: true,
              updatedAt: '2026-01-01T00:00:00+08:00',
              version: 0,
            },
            {
              id: 9003,
              type: 0,
              team: 1,
              player: { id: 1001, name: '测试门将01', jersey: 21, position: 0 },
              minute: 30,
              half: 0,
              penalty: false,
              updatedAt: '2026-01-01T00:00:00+08:00',
              version: 0,
            },
            {
              id: 9004,
              type: 1,
              team: 0,
              player: { id: 1016, name: '测试外挂01', jersey: 36, position: 3 },
              minute: 55,
              half: 1,
              penalty: false,
              updatedAt: '2026-01-01T00:00:00+08:00',
              version: 0,
            },
          ],
          derivedScore: { scoreHome: 2, scoreAway: 1 },
        },
        requestId: 'test',
      }),
    });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await page.getByRole('button', { name: '阵容' }).click();

  const keeper = page.locator('.lineup-slot').filter({ hasText: '测试门将01' });
  await expect(keeper).toHaveAttribute('aria-label', '测试门将01 的比赛数据，进球 1 次，点球 1 次');
  await expect(keeper.locator('.lineup-slot__markers')).toHaveAttribute(
    'aria-label',
    '进球 1 次，点球 1 次',
  );
  const keeperMarkers = keeper.locator('.lineup-slot__markers .lineup-marker');
  await expect(keeperMarkers).toHaveCount(2);
  await expect(keeperMarkers.nth(0)).toHaveClass(/lineup-marker--goal/);
  await expect(keeperMarkers.nth(0).locator('img')).toHaveAttribute('src', /goal[^/]*\.svg/);
  await expect(keeperMarkers.nth(1)).toHaveClass(/lineup-marker--penalty/);
  await expect(keeperMarkers.nth(1).locator('img')).toHaveAttribute('src', /penalty[^/]*\.svg/);

  const guestStarter = page.locator('.lineup-slot').filter({ hasText: '测试外挂01' });
  await expect(guestStarter).toHaveJSProperty('tagName', 'SPAN');
  await expect(guestStarter.locator('.lineup-slot__markers')).toHaveAttribute(
    'aria-label',
    '乌龙球 1 次',
  );
  const ownGoal = guestStarter.locator('.lineup-marker--own-goal');
  await expect(ownGoal.locator('img')).toHaveAttribute('src', /owgoal[^/]*\.svg/);

  const defender = page.locator('.lineup-bench-item').filter({ hasText: '测试后卫01' });
  await expect(defender).toHaveAttribute('aria-label', '测试后卫01 的比赛数据，助攻 1 次');
  const assist = defender.locator('.lineup-bench-markers .lineup-marker--assist');
  await expect(assist).toHaveCount(1);
  await expect(assist.locator('img')).toHaveAttribute('src', /assist[^/]*\.svg/);

  const guestBench = page.locator('.lineup-bench-item').filter({ hasText: '测试外挂02' });
  await expect(guestBench.locator('.lineup-bench-markers')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 阵容：按侧别缓存，往返切换不重复请求且不回到加载态', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const requests: Record<string, number> = { '0': 0, '1': 0 };
  await page.route('**/api/v1/c/matches/1001/lineups/*', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    const side = new URL(route.request().url()).pathname.split('/').pop() ?? '0';
    requests[side] = (requests[side] ?? 0) + 1;
    const data =
      side === '0'
        ? lineup1001Data
        : {
            ...lineup1001Data,
            side: 1,
            formation: { ...lineup1001Data.formation, name: '客队阵型' },
            starters: [
              {
                slotKey: 'GK',
                player: { id: 1011, name: '测试客队门将', jersey: 1, position: 0 },
              },
            ],
            bench: [],
          };
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ code: 0, message: 'ok', data, requestId: 'test' }),
    });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await page.getByRole('button', { name: '阵容' }).click();
  await expect(page.locator('.lineup-slot--filled').filter({ hasText: '测试门将01' })).toBeVisible();

  await page.locator('.lineup-side').nth(1).click();
  await expect(
    page.locator('.lineup-slot--filled').filter({ hasText: '测试客队门将' }),
  ).toBeVisible();
  await expect(page.locator('.lineup-pitch--loading')).toHaveCount(0);

  await page.locator('.lineup-side').nth(0).click();
  await expect(page.locator('.lineup-slot--filled').filter({ hasText: '测试门将01' })).toBeVisible();
  await expect(page.locator('.lineup-pitch--loading')).toHaveCount(0);
  expect(requests).toEqual({ '0': 1, '1': 1 });
  expect(errors).toEqual([]);
});

test('C03 阵容：事件加载失败时不展示标识', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await mockLineup1001(page);
  await page.route('**/api/v1/c/matches/1001/events', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 50000,
        message: '事件加载失败，请稍后重试',
        data: null,
        requestId: 'test',
      }),
    });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await page.getByRole('button', { name: '阵容' }).click();

  await expect(
    page.locator('.lineup-slot--filled').filter({ hasText: '测试门将01' }),
  ).toBeVisible();
  await expect(page.locator('.lineup-slot__markers')).toHaveCount(0);
  await expect(page.locator('.lineup-bench-markers')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 名单：球员链接携带本场历史赛季', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.route(/\/api\/v1\/c\/matches\/1002$/, async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    const response = await route.fetch();
    const body = (await response.json()) as { data: Record<string, unknown> };
    body.data = { ...body.data, season: '2024' };
    await route.fulfill({ response, json: body });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1002');

  const keeper = page.getByTestId('roster-formal').locator('[data-player-id="1001"]');
  await expect(keeper).toHaveAttribute('href', '/team/1001?season=2024');
  expect(errors).toEqual([]);
});

test('C03 作废场次：分组外挂不跳转且正式球员可跳转', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.route(/\/api\/v1\/c\/matches\/1001$/, async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    const response = await route.fetch();
    const body = (await response.json()) as { data: Record<string, unknown> };
    body.data = { ...body.data, status: 6, statusLabel: 'CANCELLED' };
    await route.fulfill({ response, json: body });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1001');
  await expect(page.getByTestId('cancelled-banner')).toContainText('报名作废');

  await page.getByRole('button', { name: '分组' }).click();
  await expectGroupingRulesLink(page);
  await expect(
    page.locator('.grouping-row--link').filter({ hasText: '测试门将01' }),
  ).toHaveAttribute('href', /\/team\/1001(\?season=\d{4})?$/);
  await expect(page.locator('.grouping-row').filter({ hasText: '测试外挂01' })).toHaveJSProperty(
    'tagName',
    'DIV',
  );
  expect(errors).toEqual([]);
});

test('C03 报名冲突：40902 行内提示后端文案并重新拉取详情', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  // 1005 的报名截止随种子执行时间滚动，长时间未重放种子时可能已截止；
  // mock 详情把截止/锁定推到未来，保证本用例只验证 40902 冲突处理。
  await page.route('**/api/v1/c/matches/1005', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    const response = await route.fetch();
    const body = await response.json();
    const future = new Date(Date.now() + 60 * 60 * 1000).toISOString();
    body.data.signupDeadline = future;
    body.data.cancelLock = future;
    body.data.startAt = future;
    await route.fulfill({ response, json: body });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1005');
  await expect(page.getByTestId('signup-button')).toBeVisible();

  // 一次生效：报名 POST 返回 40902 业务 envelope（200 不落浏览器资源错误），其余请求放行真实后端。
  let intercepted = false;
  const registrationsPath = (url: URL) => url.pathname === '/api/v1/c/matches/1005/registrations';
  await page.route(registrationsPath, async (route) => {
    if (route.request().method() === 'POST' && !intercepted) {
      intercepted = true;
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 40902,
          message: '已有有效报名/候补',
          data: null,
          requestId: 'e2e-match-conflict',
        }),
      });
      return;
    }
    await route.fallback();
  });

  const detailReload = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005' &&
      response.request().method() === 'GET',
  );
  await page.getByTestId('signup-button').click();

  // resolveWriteConflict（match 域）口径：行内展示后端 message，并恰好一次静默重取详情。
  await expect(page.getByTestId('action-error')).toContainText('已有有效报名/候补');
  expect((await detailReload).ok()).toBe(true);
  await expect(page.getByTestId('signup-button')).toBeVisible();
  expect(errors).toEqual([]);
});

test('C03 报名成功：不展示成功提示，仅静默刷新详情', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  // 报名截止随种子执行时间滚动，mock 详情保持可报名窗口。
  await page.route('**/api/v1/c/matches/1005', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    const response = await route.fetch();
    const body = await response.json();
    const future = new Date(Date.now() + 60 * 60 * 1000).toISOString();
    body.data.signupDeadline = future;
    body.data.cancelLock = future;
    body.data.startAt = future;
    await route.fulfill({ response, json: body });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1005');
  await expect(page.getByTestId('signup-button')).toBeVisible();

  // 拦截报名 POST 返回成功 envelope，不落库；随后前端应静默重取详情。
  await page.route('**/api/v1/c/matches/1005/registrations', async (route) => {
    if (route.request().method() === 'POST') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: { registration: { id: 1, status: 0 } },
          requestId: 'e2e-match-signup-ok',
        }),
      });
      return;
    }
    await route.fallback();
  });

  const detailReload = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005' &&
      response.request().method() === 'GET',
  );
  await page.getByTestId('signup-button').click();

  expect((await detailReload).ok()).toBe(true);
  await expect(page.getByTestId('action-message')).toHaveCount(0);
  await expect(page.getByTestId('action-error')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 候补报名成功：同样不展示成功提示', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.route('**/api/v1/c/matches/1005', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    const response = await route.fetch();
    const body = await response.json();
    const future = new Date(Date.now() + 60 * 60 * 1000).toISOString();
    body.data.signupDeadline = future;
    body.data.cancelLock = future;
    body.data.startAt = future;
    await route.fulfill({ response, json: body });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1005');
  await expect(page.getByTestId('signup-button')).toBeVisible();

  await page.route('**/api/v1/c/matches/1005/registrations', async (route) => {
    if (route.request().method() === 'POST') {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          code: 0,
          message: 'ok',
          data: { registration: { id: 1, status: 1 } },
          requestId: 'e2e-match-signup-waitlist',
        }),
      });
      return;
    }
    await route.fallback();
  });

  const detailReload = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005' &&
      response.request().method() === 'GET',
  );
  await page.getByTestId('signup-button').click();

  // 等待静默重取详情完成，避免用例结束时 mock 路由仍在读取响应体。
  expect((await detailReload).ok()).toBe(true);
  await expect(page.getByTestId('action-message')).toHaveCount(0);
  await expect(page.getByTestId('action-error')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C03 签到未开始提示不含报名锁定后缀', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.route('**/api/v1/c/matches/1005', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    const response = await route.fetch();
    const body = await response.json();
    const future = new Date(Date.now() + 24 * 60 * 60 * 1000).toISOString();
    body.data.status = 0;
    body.data.statusLabel = 'OPEN';
    body.data.startAt = future;
    body.data.endAt = new Date(Date.now() + 26 * 60 * 60 * 1000).toISOString();
    await route.fulfill({ response, json: body });
  });
  await page.route('**/api/v1/c/matches/1005/registrations/me', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: {
          registration: {
            id: 1,
            playerId: 1,
            type: 1,
            status: 0,
            registeredAt: '2026-01-01T09:00:00Z',
            active: true,
          },
          attendance: null,
        },
        requestId: 'e2e-match-checkin-before',
      }),
    });
  });

  await loginAs(page, '13910000023', 'Passw0rd!');
  await page.goto('/matches/1005');

  await expect(page.locator('.hint').filter({ hasText: '签到未开始' })).toHaveText(
    '签到未开始：比赛当天 00:00 开放',
  );
  expect(errors).toEqual([]);
});

test('C03 管理员：状态合法集、延期与取消并恢复', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await loginAs(page, '13910000001', 'Passw0rd!');
  await page.goto('/matches/1005');

  const select = page.getByTestId('status-select');
  await expect(select.locator('option')).toHaveCount(7);
  await expect(select.locator('option[value=""]')).toHaveCount(0);
  await expect(select.locator('option[value="5"]')).toHaveJSProperty('disabled', false);
  await expect(select.locator('option[value="6"]')).toHaveJSProperty('disabled', false);

  await chooseStatus(page, 1005, '1');
  await expect(page.locator('.match-hero__top .van-tag')).toContainText('报名截止');
  await chooseStatus(page, 1005, '0');
  await expect(page.locator('.match-hero__top .van-tag')).toContainText('报名中');

  await select.selectOption('5');
  await expect(page.getByTestId('status-start-at')).toBeVisible();
  await page.getByTestId('status-start-at').fill(shanghaiDayTime(1, 20));
  await page.getByTestId('status-end-at').fill(shanghaiDayTime(1, 22));
  const postponeResponse = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005/status' &&
      response.request().method() === 'POST',
  );
  await page.getByTestId('status-submit').click();
  const postpone = await postponeResponse;
  expect(postpone.request().headers()['idempotency-key']).toBeTruthy();
  const postponeBody = postpone.request().postDataJSON() as {
    status: number;
    version: number;
    startAt: string;
    endAt: string;
  };
  expect(postponeBody).toMatchObject({ status: 5 });
  expect(typeof postponeBody.version).toBe('number');
  expect(postponeBody.startAt).toMatch(/T12:00:00/);
  await expect(page.getByTestId('postponed-banner')).toBeVisible();

  await chooseStatus(page, 1005, '0');
  await expect(page.locator('.match-hero__top .van-tag')).toContainText('报名中');

  await select.selectOption('6');
  await page.getByTestId('status-submit').click();
  await expect(page.getByTestId('status-dialog-error')).toContainText('请输入取消原因');
  await page.getByTestId('status-reason').fill('场地原因');
  const cancelResponse = page.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/c/matches/1005/status' &&
      response.request().method() === 'POST',
  );
  await page.getByTestId('status-submit').click();
  const cancel = await cancelResponse;
  const cancelBody = cancel.request().postDataJSON() as { status: number; reason: string };
  expect(cancelBody).toMatchObject({ status: 6, reason: '场地原因' });
  await expect(page.getByTestId('cancelled-banner')).toBeVisible();
  await expect(page.getByTestId('cancelled-history')).toContainText('正式');

  await chooseStatus(page, 1005, '0');
  await expect(page.locator('.match-hero__top .van-tag')).toContainText('报名中');
  expect(errors).toEqual([]);
});

test('C03 管理员：B03 链接、返回重载与真实递补', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await loginAs(page, '13910000001', 'Passw0rd!');
  await page.goto('/matches/1002');

  const select = page.getByTestId('status-select');
  await expect(select.locator('option[value="5"]')).toHaveJSProperty('disabled', true);
  await expect(select.locator('option[value="6"]')).toHaveJSProperty('disabled', true);
  await expect(select.locator('option[value="0"]')).toHaveJSProperty('disabled', false);

  await chooseStatus(page, 1002, '0');
  await expect(page.locator('.match-hero__top .van-tag')).toContainText('报名中');

  const adminLink = page.getByTestId('roster-admin-link');
  await expect(adminLink).toHaveAttribute('href', /\/admin\/registrations\?match=1002$/);

  const rosterResponse = await page.request.get(
    '/api/v1/c/matches/1002/registrations?status=0&pageSize=100',
  );
  const roster = (await rosterResponse.json()) as RosterResponse;
  const target = roster.data.items.find((item) => item.player.id === 1002);
  expect(target).toBeTruthy();

  // C 端与 B 端使用不同的会话 Cookie（YHFC_C / YHFC_B）；B03 移除需要先建立 B 会话。
  const csrfResponse = await page.request.get('/api/v1/b/auth/csrf');
  const csrf = (await csrfResponse.json()) as {
    data: { token: string; headerName?: string };
  };
  const headerName = csrf.data.headerName ?? 'X-XSRF-TOKEN';
  const bLogin = await page.request.post('/api/v1/b/auth/login', {
    headers: { [headerName]: csrf.data.token },
    data: { phone: '13910000001', password: 'Passw0rd!' },
  });
  expect(bLogin.ok()).toBe(true);
  const bLoginBody = (await bLogin.json()) as { data: { csrfToken: string } };

  await page.route(/\/admin\/registrations\?match=1002/, (route) =>
    route.fulfill({ status: 200, contentType: 'text/html', body: '<html>admin</html>' }),
  );

  await adminLink.click();
  // 静态 stub 不执行票据兑换，因此 URL 会保留一次性票据 fragment。
  await expect(page).toHaveURL(
    /localhost:5274\/admin\/registrations\?match=1002(#ticket=[A-Za-z0-9_-]+)?$/,
  );
  errors.length = 0;

  const deleteResponse = await page.request.delete(`/api/v1/b/registrations/${target?.id ?? 0}`, {
    headers: {
      [headerName]: bLoginBody.data.csrfToken,
      'Idempotency-Key': globalThis.crypto.randomUUID(),
    },
  });
  if (!deleteResponse.ok()) {
    throw new Error(
      `DELETE /b/registrations failed: ${deleteResponse.status()} ${await deleteResponse.text()}`,
    );
  }
  const deleteBody = (await deleteResponse.json()) as { data: { promoted: boolean } };
  expect(deleteBody.data.promoted).toBe(true);

  await page.goBack();
  await expect(page).toHaveURL(/\/matches\/1002$/);
  await expect(page.getByTestId('roster-diff')).toContainText('测试后卫01 已移除');
  await expect(page.getByTestId('roster-diff')).toContainText('测试前锋01 已递补为正式报名');
  await expect(page.getByTestId('roster-formal')).toContainText('测试前锋01');
  await expect(page.getByTestId('roster-waitlist').getByTestId('roster-row')).toHaveCount(0);

  await chooseStatus(page, 1002, '4');
  await expect(page.locator('.match-hero__top .van-tag')).toContainText('已结束');
  expect(errors).toEqual([]);
});

test('C03 不存在的比赛进入 404', async ({ page }) => {
  await page.goto('/matches/999999');
  await expect(page).toHaveURL(/\/404$/);
  await expect(page.getByRole('heading', { name: '页面不存在' })).toBeVisible();
});

test('C03 加载失败可重试', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  let failed = false;

  await page.route('**/api/v1/c/matches/1005', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue();
      return;
    }
    if (!failed) {
      failed = true;
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 50001, message: '服务暂不可用', data: null }),
      });
      return;
    }
    await route.continue();
  });

  await page.goto('/matches/1005');
  await expect(page.getByText('服务暂不可用')).toBeVisible();
  await page.getByRole('button', { name: '重试' }).click();
  await expect(page.locator('.match-hero')).toBeVisible();
  expect(errors).toEqual([]);
});

test('C03 已结束比赛：事件统计卡不展示最终比分标签', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  // 1002 已结束，种子事件推导与兜底比分均为 2:2。
  await page.goto('/matches/1002');
  await page.getByRole('button', { name: '事件' }).click();
  await expect(page.getByText('比赛事件')).toBeVisible();
  await expect(page.getByText('最终比分')).toHaveCount(0);
  await expect(page.getByText('存储比分')).toHaveCount(0);

  expect(errors).toEqual([]);
});

test('C03 管理员：持 event:edit:any 可编辑他人事件且不受 24h 限制', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  // 1001 为 ADMIN 且绑定球员 1001；1002 场次已结束超过 24h，2001 是测试后卫01（1002）的进球。
  // 本地库可能被前序状态用例留在非终态：先确保已结束，避免本用例在非终态下误通过。
  await loginAs(page, '13910000001', 'Passw0rd!');
  await page.goto('/matches/1002');
  const statusSelect = page.getByTestId('status-select');
  if ((await statusSelect.inputValue()) !== '4') {
    expect((await chooseStatus(page, 1002, '4')).ok).toBe(true);
  }
  await page.getByRole('button', { name: '事件' }).click();
  await expect(page.getByText('比赛事件')).toBeVisible();

  const otherGoal = page.locator('.event-card', { hasText: '测试后卫01' }).first();
  await expect(otherGoal).toBeVisible();
  await expect(otherGoal.getByRole('button', { name: '编辑' })).toBeVisible();

  // 编辑弹窗对持 any 的账号提供换人类型，覆盖「换人事件可编辑」。
  await otherGoal.getByRole('button', { name: '编辑' }).click();
  const typeSelect = page.locator('.event-modal select').first();
  await expect(typeSelect.locator('option', { hasText: '换人' })).toHaveCount(1);

  expect(errors).toEqual([]);
});

test('C03 持 event:delete:any 可在时间线二次确认后删除任意事件', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await loginAs(page, '13910000001', 'Passw0rd!');
  await page.goto('/matches/1002');
  await page.getByRole('button', { name: '事件' }).click();

  // 拦截 DELETE，避免污染共享种子事件；同时校验请求携带 version。
  let deletedVersion: number | null = null;
  await page.route(/\/api\/v1\/c\/events\/\d+$/, async (route) => {
    if (route.request().method() !== 'DELETE') {
      await route.fallback();
      return;
    }
    const body = route.request().postDataJSON() as { version?: number } | null;
    deletedVersion = body?.version ?? null;
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: { eventId: 2001, deletedAt: '2026-12-08T12:00:00+08:00' },
        requestId: 'e2e-event-delete',
      }),
    });
  });

  const card = page.locator('.event-card', { hasText: '测试后卫01' }).first();
  await card.getByRole('button', { name: '删除' }).click();
  await page.locator('.van-dialog').getByRole('button', { name: '删除' }).click();

  await expect(page.getByText('事件已删除')).toBeVisible();
  expect(deletedVersion).not.toBeNull();
  expect(errors).toEqual([]);
});
