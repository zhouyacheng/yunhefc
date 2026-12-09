import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

const mocks = vi.hoisted(() => ({
  sessionReady: vi.fn(),
  getUser: vi.fn(),
  getPlayer: vi.fn(),
  getPermissions: vi.fn(),
  listRecentMatches: vi.fn(),
  fetchMatchDetail: vi.fn(),
  issueAdminTicket: vi.fn(),
  signupMatch: vi.fn(),
  adminEntryUrl: vi.fn(),
  invalidate: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  fetchMatchDetail: mocks.fetchMatchDetail,
  issueAdminTicket: mocks.issueAdminTicket,
  listRecentMatches: mocks.listRecentMatches,
  signupMatch: mocks.signupMatch,
}));

vi.mock('../miniprogram/utils/session', () => ({
  sessionReady: mocks.sessionReady,
  getUser: mocks.getUser,
  getPlayer: mocks.getPlayer,
  getPermissions: mocks.getPermissions,
}));

vi.mock('../miniprogram/utils/admin-entry', () => ({ adminEntryUrl: mocks.adminEntryUrl }));
vi.mock('../miniprogram/utils/invalidation', () => ({ invalidate: mocks.invalidate }));

interface HomePage {
  data: {
    quickEntries: Array<{ icon: string; title: string; url: string }>;
    canEnterAdmin: boolean;
  };
  setData(patch: Record<string, unknown>): void;
  bootstrap(): Promise<void>;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/home/index');
});

beforeEach(() => {
  mocks.sessionReady.mockResolvedValue(undefined);
  mocks.getUser.mockReturnValue(null);
  mocks.getPlayer.mockReturnValue(null);
  mocks.getPermissions.mockReturnValue([]);
  mocks.listRecentMatches.mockResolvedValue({
    items: [],
    total: 0,
    page: 1,
    pageSize: 10,
    totalPages: 0,
  });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function pageInstance(): HomePage {
  const config = pageConfig as unknown as Record<string, unknown> & {
    data: Record<string, unknown>;
  };
  const page = Object.create(config) as HomePage;
  page.data = { ...config.data } as HomePage['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

describe('MP06 首页入口', () => {
  it('未登录保留活动与公开赞助入口（不提供账本入口）', async () => {
    const page = pageInstance();
    await page.bootstrap();

    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);
  });

  it('正式球员在活动下方追加动态入口；待审核与外挂不展示（P-184）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['content:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '📸', title: '动态', url: '/pages/posts/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);

    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    await pending.bootstrap();
    expect(pending.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);

    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['activity:signup:own']);
    const external = pageInstance();
    await external.bootstrap();
    expect(external.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);
  });

  it('正式球员在活动下方追加账本入口；待审核不展示（P-192）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['ledger:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '💰', title: '账本', url: '/pages/ledger/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);

    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    await pending.bootstrap();
    expect(pending.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);

    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['ledger:view:any', 'content:view:any']);
    const all = pageInstance();
    await all.bootstrap();
    expect(all.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '💰', title: '账本', url: '/pages/ledger/index' },
      { icon: '📸', title: '动态', url: '/pages/posts/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);
  });

  it('MP06 不再提供投票入口，持 vote:view:any 也不展示（P-206）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['vote:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);
  });

  it('固定小组入口仅正式球员与管理员可见（入口位于排行榜下方）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['fixedgroup:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '👥', title: '固定小组', url: '/pages/fixed-groups/index' },
    ]);

    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    await pending.bootstrap();
    expect(pending.data.quickEntries).not.toContainEqual(
      expect.objectContaining({ title: '固定小组' }),
    );
  });

  it('球队看板入口仅持 dashboard:view:any 的正式球员可见（位于赞助下方）', async () => {
    const user = {
      id: 8,
      name: '李四',
      phoneMasked: '139****0001',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['dashboard:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '📊', title: '球队看板', url: '/packageDashboard/pages/dashboard/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
    ]);

    mocks.getPermissions.mockReturnValue(['vote:view:any']);
    const blocked = pageInstance();
    await blocked.bootstrap();
    expect(blocked.data.quickEntries).not.toContainEqual(
      expect.objectContaining({ title: '球队看板' }),
    );
  });
});
