import { Buffer } from 'node:buffer';

import { expect, test, type Page, type Route } from '@playwright/test';

import { collectConsoleErrors } from './support';

const VOTE_PERMS = ['vote:view:any'];
const PLAYER_PERMS = ['vote:view:any', 'ledger:view:any', 'content:view:any'];

/** 可被浏览器解码的 2×2 PNG；用作 mock 选项图避免外网请求。 */
const VALID_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAAXNSR0IArs4c6QAAAERlWElmTU0AKgAAAAgAAYdpAAQAAAABAAAAGgAAAAAAA6ABAAMAAAABAAEAAKACAAQAAAABAAAAAqADAAQAAAABAAAAAgAAAADtGLyqAAAAFElEQVQIHWP4z8DAAMIM////ZwAAHu8E/CH5t8cAAAAASUVORK5CYII=',
  'base64',
);
const PIXEL_DATA_URL = `data:image/png;base64,${VALID_PNG.toString('base64')}`;

/** C01 入口转正用例的最小比赛 fixture（首页 Hero 渲染所需字段）。 */
const MATCH = {
  id: 1001,
  title: '第3场 vs 聚龙FC',
  type: 0,
  typeLabel: 'FRIENDLY',
  startAt: '2099-12-01T10:00:00+08:00',
  endAt: '2099-12-01T12:00:00+08:00',
  venue: '聚龙足球场',
  season: '2099',
  homeTeamName: '橙队',
  awayTeamName: '聚龙FC',
  ourSide: 0,
  ourSideLabel: 'HOME',
  status: 0,
  statusLabel: 'SIGNING_UP',
  totalMatchNo: 3,
  seasonMatchNo: 3,
  capacity: 30,
  guestCapacity: 4,
  waitlistCapacity: 4,
  confirmedCount: 10,
  guestCount: 0,
  waitlistCount: 0,
  format: '8v8',
  signupDeadline: '2099-11-30T20:00:00+08:00',
  cancelLock: '2099-12-01T01:00:00+08:00',
  version: 0,
  myRegistration: null,
};

interface DemoOption {
  id: number;
  label: string;
  imageUrl: string | null;
  votes: number;
  share: number;
}

interface DemoDetail {
  id: number;
  title: string;
  description: string;
  status: number;
  statusLabel: string;
  deadlineAt: string;
  maxChoices: number;
  optionCount: number;
  votedCount: number;
  eligibleCount: number;
  closed: boolean;
  myChoiceOptionIds: number[];
  options: DemoOption[];
  version: number;
  createdAt: string;
}

function voteSummary(overrides: Record<string, unknown> = {}) {
  return {
    id: 301,
    title: '下赛季球衣主色选哪个？',
    status: 0,
    statusLabel: 'ONGOING',
    deadlineAt: '2099-12-02T20:00:00+08:00',
    maxChoices: 1,
    optionCount: 3,
    votedCount: 4,
    eligibleCount: 12,
    closed: false,
    balloted: false,
    ballotState: 0,
    ballotStateLabel: 'NOT_VOTED',
    createdAt: '2026-11-26T21:00:00+08:00',
    ...overrides,
  };
}

function voteDetail(overrides: Record<string, unknown> = {}): DemoDetail {
  return {
    id: 301,
    title: '下赛季球衣主色选哪个？',
    description: '赞助商给了三个配色方案，队内实名投票，截止后按票数定稿。',
    status: 0,
    statusLabel: 'ONGOING',
    deadlineAt: '2099-12-02T20:00:00+08:00',
    maxChoices: 1,
    optionCount: 3,
    votedCount: 4,
    eligibleCount: 12,
    closed: false,
    myChoiceOptionIds: [],
    options: [
      { id: 11, label: '深绿 + 金', imageUrl: null, votes: 2, share: 50 },
      { id: 12, label: '藏青 + 白', imageUrl: null, votes: 1, share: 25 },
      { id: 13, label: '墨黑 + 橙', imageUrl: PIXEL_DATA_URL, votes: 1, share: 25 },
    ],
    version: 0,
    createdAt: '2026-11-26T21:00:00+08:00',
    ...overrides,
  } as DemoDetail;
}

function envelope(data: unknown): unknown {
  return { code: 0, message: 'success', data, requestId: 'e2e' };
}

async function fulfill(route: Route, data: unknown, status = 200): Promise<void> {
  await route.fulfill({
    status,
    contentType: 'application/json',
    body: JSON.stringify(envelope(data)),
  });
}

async function fulfillError(route: Route, code: number, message: string): Promise<void> {
  // 200 + 业务错误 envelope：api-client 抛 ApiError，且不产生浏览器资源错误日志。
  await route.fulfill({
    status: 200,
    contentType: 'application/json',
    body: JSON.stringify({ code, message, data: null, requestId: 'e2e' }),
  });
}

function pageOf<T>(items: T[], pageSize = 10): unknown {
  return { items, total: items.length, page: 1, pageSize, totalPages: items.length ? 1 : 0 };
}

function meWith(permissions: string[], status = 1) {
  return {
    user: {
      id: 2,
      name: '张伟',
      phoneMasked: '139****0002',
      status,
      statusLabel: status === 0 ? 'PENDING' : 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-01-01T00:00:00+08:00',
      wechatBound: true,
    },
    player: {
      id: 2,
      name: '张伟',
      jersey: 7,
      type: 1,
      typeLabel: 'FORMAL',
      position: 2,
      positionLabel: 'MID',
      region: '上海',
      avatarUrl: null,
      skill: 3.5,
    },
    roles: ['PLAYER'],
    permissions,
    unreadCount: 0,
  };
}

async function mockSession(page: Page, permissions = VOTE_PERMS, status = 1): Promise<void> {
  await page.addInitScript(() => {
    localStorage.setItem('yunhefc.c.sessionHint', '1');
  });
  await page.route(
    (url) => url.pathname === '/api/v1/c/me',
    (route) => fulfill(route, meWith(permissions, status)),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/c/notifications/unread-count',
    (route) => fulfill(route, { count: 0 }),
  );
  // 首页登录后拉取公告条（MSC-01）与最近动态（CNT-09），未 mock 会打到真实后端并因无会话 401。
  await page.route(
    (url) => url.pathname === '/api/v1/c/messages',
    (route) => fulfill(route, { items: [] }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/c/posts',
    (route) =>
      fulfill(route, { items: [], total: 0, page: 1, pageSize: 10, totalPages: 0 }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/c/auth/csrf',
    (route) => fulfill(route, { token: 'csrf-token' }),
  );
}

interface VoteMockState {
  summaries: ReturnType<typeof voteSummary>[];
  details: Map<number, DemoDetail>;
  /** 下一次 PUT ballot 返回 40921，并把详情置为已结束（模拟截止竞态）。 */
  closeOnNextBallot: boolean;
}

/** VOT-01~04 的可变 mock：投票/改票/撤票同步更新后续 GET 的结果。 */
async function mockVotes(
  page: Page,
  state: VoteMockState,
): Promise<{ ballotBodies: { id: number; optionIds: number[] }[]; withdrawIds: number[] }> {
  const ballotBodies: { id: number; optionIds: number[] }[] = [];
  const withdrawIds: number[] = [];

  await page.route(
    (url) => url.pathname === '/api/v1/c/votes',
    async (route) => {
      const scope = Number(new URL(route.request().url()).searchParams.get('scope') ?? '0');
      const items = state.summaries.filter((vote) =>
        scope === 2 ? true : scope === 1 ? vote.status !== 0 : vote.status === 0,
      );
      await fulfill(route, pageOf(items));
    },
  );

  await page.route(
    (url) => /^\/api\/v1\/c\/votes\/\d+$/.test(url.pathname),
    async (route) => {
      const id = Number(new URL(route.request().url()).pathname.split('/').pop());
      const found = state.details.get(id);
      if (!found) {
        await fulfillError(route, 40401, '投票不存在或已删除');
        return;
      }
      await fulfill(route, found);
    },
  );

  await page.route(
    (url) => /^\/api\/v1\/c\/votes\/\d+\/ballot$/.test(url.pathname),
    async (route) => {
      const id = Number(new URL(route.request().url()).pathname.split('/').at(-2));
      const found = state.details.get(id);
      if (!found) {
        await fulfillError(route, 40401, '投票不存在或已删除');
        return;
      }
      if (route.request().method() === 'PUT') {
        const body = JSON.parse(route.request().postData() ?? '{}') as { optionIds: number[] };
        ballotBodies.push({ id, optionIds: body.optionIds });
        if (state.closeOnNextBallot) {
          state.closeOnNextBallot = false;
          found.status = 1;
          found.statusLabel = 'CLOSED';
          found.closed = true;
          await fulfillError(route, 40921, '投票已结束或已取消');
          return;
        }
        const previous = found.myChoiceOptionIds;
        for (const option of found.options) {
          if (previous.includes(option.id)) {
            option.votes -= 1;
          }
          if (body.optionIds.includes(option.id)) {
            option.votes += 1;
          }
        }
        if (!previous.length && body.optionIds.length) {
          found.votedCount += 1;
        }
        found.myChoiceOptionIds = [...body.optionIds];
        const totalVotes = found.options.reduce((sum, option) => sum + option.votes, 0);
        for (const option of found.options) {
          option.share = Math.round((option.votes / Math.max(totalVotes, 1)) * 1000) / 10;
        }
        await fulfill(route, found);
        return;
      }
      if (route.request().method() === 'DELETE') {
        withdrawIds.push(id);
        if (found.myChoiceOptionIds.length) {
          for (const option of found.options) {
            if (found.myChoiceOptionIds.includes(option.id)) {
              option.votes -= 1;
            }
          }
          found.votedCount = Math.max(0, found.votedCount - 1);
          found.myChoiceOptionIds = [];
          const totalVotes = found.options.reduce((sum, option) => sum + option.votes, 0);
          for (const option of found.options) {
            option.share = Math.round((option.votes / Math.max(totalVotes, 1)) * 1000) / 10;
          }
        }
        await fulfill(route, { withdrawn: true });
        return;
      }
      await route.fallback();
    },
  );

  return { ballotBodies, withdrawIds };
}

function defaultState(): VoteMockState {
  return {
    summaries: [
      voteSummary(),
      voteSummary({
        id: 302,
        title: '赛季收官聚餐候选时间',
        closed: true,
        optionCount: 3,
        maxChoices: 2,
      }),
      voteSummary({
        id: 303,
        title: '年度队内评选：最佳进步球员',
        status: 1,
        statusLabel: 'CLOSED',
        closed: true,
        balloted: true,
        ballotState: 1,
        ballotStateLabel: 'VOTED',
      }),
      voteSummary({
        id: 304,
        title: '征集：训练歌单主题',
        status: 2,
        statusLabel: 'CANCELLED',
        ballotState: 2,
        ballotStateLabel: 'REVOKED',
      }),
    ],
    details: new Map([
      [301, voteDetail()],
      [
        303,
        voteDetail({
          id: 303,
          title: '年度队内评选：最佳进步球员',
          status: 1,
          statusLabel: 'CLOSED',
          closed: true,
          myChoiceOptionIds: [11],
          votedCount: 6,
        }),
      ],
      [
        304,
        voteDetail({
          id: 304,
          title: '征集：训练歌单主题',
          status: 2,
          statusLabel: 'CANCELLED',
        }),
      ],
      [
        305,
        voteDetail({
          id: 305,
          title: '赛季收官聚餐候选时间（可多选）',
          maxChoices: 2,
          options: [
            { id: 21, label: '周五晚 18:30', imageUrl: null, votes: 1, share: 50 },
            { id: 22, label: '周六午 12:00', imageUrl: null, votes: 1, share: 50 },
            { id: 23, label: '周六晚 18:00', imageUrl: null, votes: 0, share: 0 },
          ],
        }),
      ],
    ]),
    closeOnNextBallot: false,
  };
}

test('C15 访客：列表与详情均引导登录，不发起投票请求', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const voteRequests: string[] = [];
  page.on('request', (request) => {
    if (new URL(request.url()).pathname.startsWith('/api/v1/c/votes')) {
      voteRequests.push(request.url());
    }
  });

  await page.goto('/votes');
  await expect(page.getByTestId('vote-list-guest')).toContainText('登录后查看投票');
  await expect(page.getByTestId('vote-list-guest')).toContainText('投票仅对球队成员开放');
  await expect(page.getByRole('button', { name: '去登录' })).toBeVisible();

  await page.goto('/votes/301');
  await expect(page.getByTestId('vote-detail-guest')).toContainText('登录后查看投票');

  expect(voteRequests).toEqual([]);
  expect(errors).toEqual([]);
});

test('C15 待审核：提示账号待审核，不发起投票请求', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  const voteRequests: string[] = [];
  page.on('request', (request) => {
    if (new URL(request.url()).pathname.startsWith('/api/v1/c/votes')) {
      voteRequests.push(request.url());
    }
  });
  await mockSession(page, VOTE_PERMS, 0);

  await page.goto('/votes');
  await expect(page.getByTestId('vote-list-pending')).toContainText('账号待审核，暂不能查看投票');
  expect(voteRequests).toEqual([]);
  expect(errors).toEqual([]);
});

test('C15 外挂（无 vote:view:any）：仅正式球员与管理员可见', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page, ['activity:signup:own']);

  await page.goto('/votes');
  await expect(page.getByTestId('vote-list-blocked')).toContainText('投票仅正式球员与管理员可见');
  expect(errors).toEqual([]);
});

test('C15 列表：筛选栏、卡片三态与分页参数', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page);
  const state = defaultState();
  await mockVotes(page, state);
  const listQueries: URLSearchParams[] = [];
  page.on('request', (request) => {
    const url = new URL(request.url());
    if (url.pathname === '/api/v1/c/votes') {
      listQueries.push(url.searchParams);
    }
  });

  await page.goto('/votes');
  // 默认进行中：301 未投、302 进行中但已过截止按已结束展示（读侧 closed 兜底）。
  await expect(page.locator('.vote-card')).toHaveCount(2);
  const ongoing = page.locator('.vote-card[data-vote-id="301"]');
  await expect(ongoing).toContainText('下赛季球衣主色选哪个？');
  await expect(ongoing.locator('.status-tag')).toHaveText('进行中');
  await expect(ongoing).toContainText('已投 4 / 应投 12');
  await expect(ongoing).toContainText('我的投票：未投');
  await expect(ongoing).toContainText('3 个选项');
  await expect(ongoing.getByRole('button', { name: '去投票' })).toBeVisible();
  const autoClosed = page.locator('.vote-card[data-vote-id="302"]');
  await expect(autoClosed.locator('.status-tag')).toHaveText('已结束');
  await expect(autoClosed.getByRole('button', { name: '看结果' })).toBeVisible();

  // 已结束范围含已取消；本人投票三态展示。
  const scopeSelect = page.getByLabel('投票范围');
  await scopeSelect.selectOption('1');
  await expect(page).toHaveURL(/\/votes\?scope=1$/);
  await expect(page.locator('.vote-card')).toHaveCount(2);
  await expect(page.locator('.vote-card[data-vote-id="303"]')).toContainText('我的投票：已投');
  await expect(page.locator('.vote-card[data-vote-id="303"] .status-tag')).toHaveText('已结束');
  await expect(page.locator('.vote-card[data-vote-id="304"]')).toContainText('我的投票：已撤');
  await expect(page.locator('.vote-card[data-vote-id="304"] .status-tag')).toHaveText('已取消');

  // 全部范围；默认 scope=0 不写 URL。
  await scopeSelect.selectOption('2');
  await expect(page).toHaveURL(/\/votes\?scope=2$/);
  await expect(page.locator('.vote-card')).toHaveCount(4);
  await scopeSelect.selectOption('0');
  await expect(page).toHaveURL(/\/votes$/);

  // P-178：状态筛选即改即生效（mock 只按范围切分，断言请求参数）；「全部」不携带 status。
  await page.getByLabel('投票状态').selectOption('1');
  await expect.poll(() => listQueries.at(-1)?.get('status')).toBe('1');
  await page.getByLabel('投票状态').selectOption('');
  await expect.poll(() => listQueries.at(-1)?.get('status')).toBeNull();

  // 分页白名单参数即改即生效。
  await page.getByLabel('投票每页条数').selectOption('20');
  await expect.poll(() => listQueries.at(-1)?.get('pageSize')).toBe('20');
  expect(listQueries.at(-1)?.get('page')).toBe('1');
  expect(errors).toEqual([]);
});

test('C15 详情：单选投票 → 改票 → 撤票全链路', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page);
  const state = defaultState();
  const { ballotBodies, withdrawIds } = await mockVotes(page, state);

  await page.goto('/votes/301');
  await expect(page.getByTestId('vote-detail')).toContainText('下赛季球衣主色选哪个？');
  await expect(page.getByTestId('vote-countdown')).toContainText('距截止');
  await expect(page.getByTestId('vote-detail')).toContainText('已投 4 / 应投 12');
  await expect(page.locator('.vote-option')).toHaveCount(3);
  await expect(page.locator('.vote-option[data-option-id="13"] img')).toBeVisible();

  // 投票：弹窗单选点选，提交经 VOT-03 整批替换。
  await page.getByTestId('vote-ballot-open').click();
  await expect(page.locator('.ballot-popup')).toContainText('单选');
  await page.locator('.ballot-option[data-option-id="12"]').click();
  await page.getByTestId('vote-submit').click();
  await expect(page.getByText('投票成功')).toBeVisible();
  expect(ballotBodies).toEqual([{ id: 301, optionIds: [12] }]);
  const picked = page.locator('.vote-option[data-option-id="12"]');
  await expect(picked).toContainText('我的选择');
  await expect(picked).toContainText('2 票');
  await expect(page.getByTestId('vote-detail')).toContainText('已投 5 / 应投 12');

  // 改票：弹窗回填本人选择，更新后旧选择票数回退。
  await expect(page.getByTestId('vote-ballot-open')).toHaveText('改票');
  await page.getByTestId('vote-ballot-open').click();
  await expect(page.locator('.ballot-option[data-option-id="12"]')).toHaveAttribute(
    'aria-checked',
    'true',
  );
  await page.locator('.ballot-option[data-option-id="11"]').click();
  await page.getByTestId('vote-submit').click();
  await expect(page.getByText('投票已更新')).toBeVisible();
  expect(ballotBodies.at(-1)).toEqual({ id: 301, optionIds: [11] });
  await expect(page.locator('.vote-option[data-option-id="11"]')).toContainText('我的选择');
  await expect(page.locator('.vote-option[data-option-id="12"]')).not.toContainText('我的选择');

  // 撤票：二次确认后经 VOT-04，撤票后可再投。
  await page.getByTestId('vote-withdraw').click();
  await expect(page.locator('.van-dialog')).toContainText('确认撤回');
  await page.getByRole('button', { name: '撤回', exact: true }).click();
  await expect(page.getByText('已撤票')).toBeVisible();
  expect(withdrawIds).toEqual([301]);
  await expect(page.locator('.vote-option--picked')).toHaveCount(0);
  await expect(page.getByTestId('vote-ballot-open')).toHaveText('投票');
  await expect(page.getByTestId('vote-detail')).toContainText('已投 4 / 应投 12');
  expect(errors).toEqual([]);
});

test('C15 详情：多选上限与空提交校验', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page);
  const state = defaultState();
  const { ballotBodies } = await mockVotes(page, state);

  await page.goto('/votes/305');
  await page.getByTestId('vote-ballot-open').click();
  await expect(page.locator('.ballot-popup')).toContainText('最多选 2 项');

  // 空提交拦截。
  await page.getByTestId('vote-submit').click();
  await expect(page.locator('.ballot-popup .action-error')).toContainText('请至少选择 1 个选项');
  expect(ballotBodies).toEqual([]);

  // 超出 maxChoices 拒绝并提示。
  await page.locator('.ballot-option[data-option-id="21"]').click();
  await page.locator('.ballot-option[data-option-id="22"]').click();
  await page.locator('.ballot-option[data-option-id="23"]').click();
  await expect(page.locator('.van-toast__text')).toHaveText('最多选 2 项');
  await expect(page.locator('.ballot-option[data-option-id="23"]')).toHaveAttribute(
    'aria-checked',
    'false',
  );
  await page.getByTestId('vote-submit').click();
  await expect(page.getByText('投票成功')).toBeVisible();
  expect(ballotBodies).toEqual([{ id: 305, optionIds: [21, 22] }]);
  expect(errors).toEqual([]);
});

test('C15 选项图：签名失败占位，投票刷新后新 URL 自动重试', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page);
  const state = defaultState();
  const detail = voteDetail();
  const oldUrl = 'https://cdn.example.com/vote/13-old.png';
  const newUrl = 'https://cdn.example.com/vote/13-new.png';
  detail.options[2].imageUrl = oldUrl;
  state.details.set(301, detail);
  await mockVotes(page, state);
  let imageAvailable = false;
  await page.route('https://cdn.example.com/**', async (route) => {
    if (imageAvailable) {
      await route.fulfill({ status: 200, contentType: 'image/png', body: VALID_PNG });
    } else {
      await route.abort();
    }
  });

  await page.goto('/votes/301');
  const option = page.locator('.vote-option[data-option-id="13"]');
  await expect(option.locator('.vote-option__broken')).toHaveText('图片加载失败');

  // 投票成功的写响应带回新签名 URL：占位按 URL 键控即自动恢复（按选项 id 键控会永久占位）。
  imageAvailable = true;
  detail.options[2].imageUrl = newUrl;
  await page.getByTestId('vote-ballot-open').click();
  await page.locator('.ballot-option[data-option-id="13"]').click();
  await page.getByTestId('vote-submit').click();
  await expect(page.getByText('投票成功')).toBeVisible();
  await expect(option.locator('img.vote-option__image')).toBeVisible();
  await expect(option.locator('.vote-option__broken')).toHaveCount(0);
  // 唯一允许的 console error 是刻意模拟的图片资源失败。
  expect(errors.filter((message) => !message.includes('Failed to load resource'))).toEqual([]);
});

test('C15 终态：只读与并列裁定提示，无投票操作', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page);
  await mockVotes(page, defaultState());

  // 已结束：保留本人选择高亮，提示并列裁定。
  await page.goto('/votes/303');
  await expect(page.getByTestId('vote-detail')).toContainText('年度队内评选');
  await expect(page.getByTestId('vote-closed-notice')).toContainText('投票已结束');
  await expect(page.getByTestId('vote-closed-notice')).toContainText('并列结果由管理员裁定');
  await expect(page.getByTestId('vote-ballot-open')).toHaveCount(0);
  await expect(page.getByTestId('vote-withdraw')).toHaveCount(0);
  await expect(page.getByTestId('vote-countdown')).toHaveCount(0);
  await expect(page.locator('.vote-option[data-option-id="11"]')).toContainText('我的选择');

  // 已取消：只读留痕。
  await page.goto('/votes/304');
  await expect(page.getByTestId('vote-closed-notice')).toContainText('投票已取消');
  await expect(page.getByTestId('vote-ballot-open')).toHaveCount(0);

  // 不存在：40401 占位与返回列表。
  await page.goto('/votes/999');
  await expect(page.getByText('投票不存在或已删除')).toBeVisible();
  await page.getByRole('button', { name: '返回投票列表' }).click();
  await expect(page).toHaveURL(/\/votes$/);
  expect(errors).toEqual([]);
});

test('C15 冲突：40921 提示并刷新详情为终态', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page);
  const state = defaultState();
  state.closeOnNextBallot = true;
  await mockVotes(page, state);

  await page.goto('/votes/301');
  await page.getByTestId('vote-ballot-open').click();
  await page.locator('.ballot-option[data-option-id="11"]').click();
  await page.getByTestId('vote-submit').click();

  await expect(page.getByText('投票已结束或已取消')).toBeVisible();
  await expect(page.locator('.ballot-popup')).not.toBeVisible();
  await expect(page.getByTestId('vote-closed-notice')).toContainText('并列结果由管理员裁定');
  await expect(page.getByTestId('vote-ballot-open')).toHaveCount(0);
  await expect(page.locator('.vote-detail .status-tag')).toHaveText('已结束');
  expect(errors).toEqual([]);
});

test('C01 入口转正：正式球员入口序列追加投票，二期网格仅剩资产与荣誉', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page, PLAYER_PERMS);
  // 入口点击后进入 C15：列表请求也须 mock，否则本地后端在跑时真实 401 会触发登录跳转。
  await mockVotes(page, defaultState());
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches',
    (route) => fulfill(route, pageOf([MATCH], 4)),
  );
  await page.route(
    (url) => /^\/api\/v1\/c\/matches\/\d+$/.test(url.pathname),
    (route) => fulfill(route, MATCH),
  );

  await page.goto('/');
  await expect(page.locator('.home-entry[href="/votes"]')).toBeVisible();
  expect(
    await page
      .locator('.home-entry')
      .evaluateAll((els) => els.map((el) => el.getAttribute('href'))),
  ).toEqual([
    '/activities',
    '/ledger',
    '/sponsors',
    '/votes',
    '/leaderboards',
    '/cooperation',
    '/grouping-rules',
  ]);
  // 动态不再作为入口，改为首页最近动态区块（本用例 mock 为空列表时隐藏）。
  await expect(page.locator('.home-entry[href="/posts"]')).toHaveCount(0);
  await expect(page.locator('.home-posts')).toHaveCount(0);
  // P-200：固定小组入口需要 fixedgroup:view:any；本用例的 mock 权限不含该码，故不展示。
  await expect(page.locator('.home-entry[href="/fixed-groups"]')).toHaveCount(0);
  await expect(page.locator('.feature-card').filter({ hasText: '投票' })).toHaveCount(0);
  await expect(page.locator('.feature-card').filter({ hasText: '资产与荣誉' })).toBeVisible();
  await expect(page.locator('.home-firepower')).toContainText('将在二期上线');

  // 入口进入 C15 列表。
  await page.locator('.home-entry[href="/votes"]').click();
  await expect(page).toHaveURL(/\/votes$/);
  expect(errors).toEqual([]);
});

test('C01 访客与待审核：不展示投票入口，占位卡已移除', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await page.route(
    (url) => url.pathname === '/api/v1/c/matches',
    (route) => fulfill(route, pageOf([MATCH], 4)),
  );
  await page.route(
    (url) => /^\/api\/v1\/c\/matches\/\d+$/.test(url.pathname),
    (route) => fulfill(route, MATCH),
  );

  await page.goto('/');
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/votes"]')).toHaveCount(0);
  await expect(page.locator('.feature-card').filter({ hasText: '投票' })).toHaveCount(0);

  await mockSession(page, VOTE_PERMS, 0);
  await page.goto('/');
  await expect(page.locator('.home-entry[href="/activities"]')).toBeVisible();
  await expect(page.locator('.home-entry[href="/votes"]')).toHaveCount(0);
  expect(errors).toEqual([]);
});

test('C06 通知落点：refType=VOTE 跳投票详情；管理员见管理入口', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page, [...VOTE_PERMS, 'vote:manage:any']);
  const state = defaultState();
  await mockVotes(page, state);
  await page.route(
    (url) => url.pathname === '/api/v1/c/notifications',
    (route) =>
      fulfill(route, {
        items: [
          {
            id: 91,
            type: 15,
            typeLabel: 'VOTE_CREATED',
            title: '新投票：下赛季球衣主色选哪个？',
            body: '管理员发起了新投票，截止前可投票。',
            refType: 'VOTE',
            refId: 301,
            readAt: null,
            createdAt: '2026-11-28T10:00:00+08:00',
          },
        ],
        total: 1,
        page: 1,
        pageSize: 10,
        totalPages: 1,
      }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/c/notifications/91/read',
    (route) => fulfill(route, { readAt: '2026-11-29T10:00:00+08:00' }),
  );
  await page.route(
    (url) => url.pathname === '/api/v1/c/me/registrations',
    (route) => fulfill(route, pageOf([])),
  );

  await page.goto('/profile');
  await expect(page.locator('.notification-item')).toContainText('查看投票');
  await page.locator('.notification-item').click();
  await expect(page).toHaveURL(/\/votes\/301$/);
  await expect(page.getByTestId('vote-detail')).toContainText('下赛季球衣主色选哪个？');
  // 管理员「管理」入口跳 B14；C 端不提供创建操作。
  await expect(page.getByTestId('vote-admin-entry')).toBeVisible();
  expect(errors).toEqual([]);
});

test('C15 普通投票人：无管理入口，只见票数与本人选择', async ({ page }) => {
  const errors = collectConsoleErrors(page);
  await mockSession(page);
  await mockVotes(page, defaultState());

  await page.goto('/votes/301');
  await expect(page.getByTestId('vote-admin-entry')).toHaveCount(0);
  await expect(page.getByTestId('vote-detail')).not.toContainText('投票人明细');
  await expect(page.locator('.vote-option')).toHaveCount(3);
  await expect(page.locator('.vote-option').first()).toContainText('票');
  expect(errors).toEqual([]);
});
