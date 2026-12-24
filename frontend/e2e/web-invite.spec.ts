import { expect, test } from '@playwright/test';

import { collectConsoleErrors, loginAs } from './support';

test('C07：访客看到入队邀请并带邀请上下文去登录/注册', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  await page.goto('/invite/B3-INVITE-TEAM');
  await expect(page.getByRole('heading', { name: '邀请' })).toBeVisible();

  const card = page.getByTestId('invite-team');
  await expect(card).toContainText('入队邀请');
  await expect(card).toContainText('云河FC');

  const facts = card.getByTestId('invite-facts');
  await expect(facts).toContainText('邀请人');
  await expect(facts).toContainText('测试后卫01');
  await expect(facts).toContainText('剩余次数');
  await expect(facts).toContainText('不限');
  await expect(page.getByRole('button', { name: '加入球队' })).toHaveCount(0);

  await page.getByRole('button', { name: '注册', exact: true }).click();
  await expect(page).toHaveURL(/\/login\?/);
  const registerUrl = new URL(page.url());
  expect(registerUrl.searchParams.get('mode')).toBe('register');
  expect(registerUrl.searchParams.get('redirect')).toBe('/invite/B3-INVITE-TEAM');
  expect(registerUrl.searchParams.get('inviteToken')).toBe('B3-INVITE-TEAM');

  await page.goto('/invite/B3-INVITE-TEAM');
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await expect(page).toHaveURL(/\/login\?/);
  expect(new URL(page.url()).searchParams.get('redirect')).toBe('/invite/B3-INVITE-TEAM');

  expect(errors).toEqual([]);
});

test('C07：球员接受比赛邀请后进入比赛详情', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  // 1002/1001 在共享套件内登录次数接近每手机号 10 次/分钟限流；
  // 改用 1021（待审核）验证比赛邀请对 PENDING 同样放行，且不改变账号状态。
  await loginAs(page, '13910000021', 'Passw0rd!');
  await page.goto('/invite/B3-INVITE-MATCH');

  const card = page.getByTestId('invite-match');
  await expect(card).toContainText('比赛邀请');
  await expect(card).toContainText('B3首页联调赛');

  await expect(card).toContainText(/\d{4}\/\d{2}\/\d{2} 周[一二三四五六日]/);
  // 跨天时 formatTimeRange 会补结束日期（22:00–12/02 02:00），种子时间随执行时刻滚动，需兼容两种形态。
  await expect(card).toContainText(/\d{2}:\d{2}–(\d{2}\/\d{2} )?\d{2}:\d{2}/);

  const facts = card.getByTestId('invite-facts');
  await expect(facts).toContainText('报名截止');
  await expect(facts).toContainText('报名锁定');
  await expect(facts).toContainText('赛季第5场（累计5场）');
  await expect(facts).toContainText('聚龙足球场');
  await expect(facts).toContainText('名额');
  await expect(facts).toContainText('有效期至');
  await expect(facts).toContainText('剩余次数');

  await page.getByRole('button', { name: '去比赛' }).click();
  await expect(page).toHaveURL(/\/matches\/1005$/);

  expect(errors).toEqual([]);
});

test('C07：不存在的邀请进入 404', async ({ page }) => {
  // 真实 404 资源会留下浏览器网络日志，本用例只断言页面结果。
  await page.goto('/invite/B3-INVITE-MISSING');
  await expect(page).toHaveURL(/\/404$/);
  await expect(page.getByRole('heading', { name: '页面不存在' })).toBeVisible();
});

test('C07：过期、撤销与用尽的邀请显示失效说明', async ({ page }) => {
  const errors = collectConsoleErrors(page);

  for (const [token, reason] of [
    ['B3-INVITE-EXPIRED', '该邀请已过期'],
    ['B3-INVITE-REVOKED', '该邀请已被撤销'],
    ['B3-INVITE-EXHAUSTED', '该邀请的使用次数已用完'],
  ] as const) {
    await page.goto(`/invite/${token}`);
    const card = page.getByTestId('invite-invalid');
    await expect(card).toContainText(reason);
    await expect(card.locator('.match-type-tag--internal')).toHaveText('入队邀请');
    await expect(card.locator('.invalid-ticket__meta')).toContainText('邀请人 测试后卫01');
    await expect(card.locator('.invalid-ticket__meta')).toContainText('有效期至');
    await expect(card.locator('.invalid-ticket__stamp')).toHaveCount(0);
    await expect(card.locator('.invalid-ticket__dot')).toHaveCount(0);
    await expect(card.locator('.invalid-ticket__notch')).toHaveCount(0);
    await expect(card.locator('.invalid-ticket__help')).toHaveCount(0);
    await expect(page.getByRole('button', { name: '加入球队' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: '登录', exact: true })).toHaveCount(0);
  }

  await page.getByRole('button', { name: '返回首页' }).click();
  await expect(page).toHaveURL(/\/$/);

  expect(errors).toEqual([]);
});

test('C07：比赛邀请失效展示类型、赛季场次与邀请人信息', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route('**/api/v1/c/invites/EXPIRED-MATCH', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: {
          id: 6001,
          type: 1,
          typeLabel: 'MATCH',
          team: { id: 1, name: '云河FC', shortName: '云河FC' },
          matchId: 1005,
          match: {
            id: 1005,
            title: '周六队内赛',
            season: '2026',
            seasonMatchNo: 52,
            totalMatchNo: 209,
            startAt: '2026-12-19T16:00:00+08:00',
            endAt: '2026-12-19T18:00:00+08:00',
            venue: '聚龙足球场',
            status: 0,
            homeTeamName: '橙队',
            awayTeamName: '兰队',
          },
          inviter: { id: 1002, name: '测试后卫01' },
          expiresAt: '2026-12-15T21:37:00+08:00',
          maxUses: 5,
          usedCount: 1,
          remainingUses: 4,
          status: 2,
          statusLabel: 'EXPIRED',
          exhausted: false,
          createdAt: '2026-12-08T21:37:00+08:00',
        },
      }),
    }),
  );
  await page.route('**/api/v1/c/matches/1005', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ code: 0, message: 'ok', data: { venue: '聚龙足球场' } }),
    }),
  );

  await page.goto('/invite/EXPIRED-MATCH');
  const card = page.getByTestId('invite-invalid');
  await expect(card).toContainText('该邀请已过期');
  await expect(card.locator('.match-type-tag--external')).toHaveText('比赛邀请');
  await expect(card).toContainText('周六队内赛');
  await expect(card).toContainText('2026/12/19 周六 16:00–18:00');
  await expect(card).toContainText('2026赛季第52场（累计209场）');
  await expect(card).toContainText('聚龙足球场');
  await expect(card.locator('.invalid-ticket__meta')).toContainText('邀请人 测试后卫01');
  await expect(card.locator('.invalid-ticket__meta')).toContainText('有效期至 2026/12/15 21:37');
  expect(errors).toEqual([]);
});


test('C07：活动邀请展示活动信息与有效期并可进入活动详情', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route('**/api/v1/c/invites/ACTIVITY-INVITE', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: {
          id: 6010,
          type: 2,
          typeLabel: 'ACTIVITY',
          team: { id: 1, name: '云河FC', shortName: '云河FC' },
          matchId: null,
          match: null,
          activityId: 9001,
          activity: {
            id: 9001,
            title: '赛季收官聚餐',
            type: 0,
            typeLabel: 'DINNER',
            startAt: '2099-12-06T18:30:00+08:00',
            endAt: '2099-12-06T21:00:00+08:00',
            signupDeadline: '2099-12-04T20:00:00+08:00',
            capacity: 20,
            signupCount: 12,
            location: '老地方火锅（体育中心店）',
            status: 0,
            statusLabel: 'SIGNUP_OPEN',
          },
          inviter: { id: 1002, name: '测试后卫01' },
          expiresAt: '2099-12-10T21:37:00+08:00',
          maxUses: null,
          usedCount: 0,
          remainingUses: null,
          status: 0,
          statusLabel: 'ACTIVE',
          exhausted: false,
          createdAt: '2099-12-03T21:37:00+08:00',
        },
      }),
    }),
  );

  await page.route('**/api/v1/c/activities/9001', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: {
          id: 9001,
          title: '赛季收官聚餐',
          type: 0,
          typeLabel: 'DINNER',
          startAt: '2099-12-06T18:30:00+08:00',
          endAt: '2099-12-06T21:00:00+08:00',
          signupDeadline: '2099-12-04T20:00:00+08:00',
          capacity: 20,
          familyAllowed: true,
          costPerPerson: 120,
          location: '老地方火锅（体育中心店）',
          locationImageUrls: [],
          description: null,
          status: 0,
          statusLabel: 'SIGNUP_OPEN',
          signupCount: 12,
          signupOpen: true,
          version: 0,
          mySignup: null,
        },
      }),
    }),
  );

  await page.goto('/invite/ACTIVITY-INVITE');
  const card = page.getByTestId('invite-activity');
  await expect(card).toContainText('赛季收官聚餐');
  await expect(card).toContainText('活动邀请');
  await expect(card).toContainText('2099/12/06 周日');
  await expect(card).toContainText('18:30–21:00');
  const facts = card.getByTestId('invite-facts');
  await expect(facts).toContainText('活动类型');
  await expect(facts).toContainText('聚餐');
  await expect(facts).toContainText('老地方火锅（体育中心店）');
  await expect(facts).toContainText('12 / 20');
  await expect(facts).toContainText('邀请人');
  await expect(facts).toContainText('测试后卫01');
  await expect(facts).toContainText('有效期至');
  await expect(facts).toContainText('2099/12/10 21:37');

  await page.getByTestId('activity-invite-go').click();
  await expect(page).toHaveURL(/\/activities\/9001$/);
  expect(errors).toEqual([]);
});

test('C07：过期活动邀请显示活动失效票根', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route('**/api/v1/c/invites/EXPIRED-ACTIVITY', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        code: 0,
        message: 'ok',
        data: {
          id: 6011,
          type: 2,
          typeLabel: 'ACTIVITY',
          team: { id: 1, name: '云河FC', shortName: '云河FC' },
          matchId: null,
          match: null,
          activityId: 9001,
          activity: {
            id: 9001,
            title: '赛季收官聚餐',
            type: 0,
            typeLabel: 'DINNER',
            startAt: '2099-12-06T18:30:00+08:00',
            endAt: '2099-12-06T21:00:00+08:00',
            signupDeadline: '2099-12-04T20:00:00+08:00',
            capacity: 20,
            signupCount: 12,
            location: '老地方火锅（体育中心店）',
            status: 0,
            statusLabel: 'SIGNUP_OPEN',
          },
          inviter: { id: 1002, name: '测试后卫01' },
          expiresAt: '2099-12-01T21:37:00+08:00',
          maxUses: null,
          usedCount: 0,
          remainingUses: null,
          status: 2,
          statusLabel: 'EXPIRED',
          exhausted: false,
          createdAt: '2099-11-24T21:37:00+08:00',
        },
      }),
    }),
  );

  await page.goto('/invite/EXPIRED-ACTIVITY');
  const card = page.getByTestId('invite-invalid');
  await expect(card).toContainText('该邀请已过期');
  await expect(card.locator('.match-type-tag--activity')).toHaveText('活动邀请');
  await expect(card).toContainText('赛季收官聚餐');
  await expect(card).toContainText('2099/12/06 周日 18:30–21:00');
  await expect(card).toContainText('聚餐');
  await expect(card).toContainText('老地方火锅（体育中心店）');
  await expect(card.locator('.invalid-ticket__meta')).toContainText('邀请人 测试后卫01');
  await expect(card.locator('.invalid-ticket__meta')).toContainText('有效期至 2099/12/01 21:37');
  expect(errors).toEqual([]);
});
