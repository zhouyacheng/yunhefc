import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { InviteLanding } from '../miniprogram/types/api';

const mocks = vi.hoisted(() => ({
  acceptInvite: vi.fn(),
  fetchInvite: vi.fn(),
  fetchMatchDetail: vi.fn(),
  sessionReady: vi.fn(),
  getUser: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  acceptInvite: mocks.acceptInvite,
  fetchInvite: mocks.fetchInvite,
  fetchMatchDetail: mocks.fetchMatchDetail,
}));

vi.mock('../miniprogram/utils/session', () => ({
  sessionReady: mocks.sessionReady,
  getUser: mocks.getUser,
}));

vi.mock('../miniprogram/utils/permissions', () => ({
  isPending: () => false,
}));

interface TestPage {
  data: Record<string, unknown>;
  setData: (patch: Record<string, unknown>) => void;
  onLoad: (query: Record<string, string | undefined>) => void;
  load: () => Promise<void>;
  accept: () => Promise<void>;
  goActivity: () => void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

function expiredMatchInvite(patch: Partial<InviteLanding> = {}): InviteLanding {
  return {
    id: 6001,
    type: 1,
    typeLabel: 'MATCH',
    team: { id: 1, name: '云河FC', shortName: '云河FC' },
    matchId: 1005,
    activityId: null,
    activity: null,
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
    ...patch,
  };
}

function pageInstance(): TestPage {
  const config = pageConfig as Record<string, unknown> & { data: Record<string, unknown> };
  const page = Object.create(config) as TestPage;
  page.data = { ...config.data };
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

beforeAll(async () => {
  (globalThis as unknown as { Page: (config: unknown) => void }).Page = (config) => {
    pageConfig = config as typeof pageConfig;
  };
  await import('../miniprogram/pages/invite/index');
});

beforeEach(() => {
  Object.values(mocks).forEach((mock) => mock.mockReset());
  mocks.sessionReady.mockResolvedValue(undefined);
  mocks.getUser.mockReturnValue(null);
  mocks.fetchMatchDetail.mockResolvedValue(null);
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('MP13 比赛邀请失效', () => {
  it('展示赛季场次、邀请人与有效期，且不再保留状态戳字段', async () => {
    mocks.fetchInvite.mockResolvedValue(expiredMatchInvite());

    const page = pageInstance();
    page.onLoad({ token: 'EXPIRED-MATCH' });
    await page.load();

    expect(page.data.notFound).toBe(false);
    expect(page.data.usable).toBe(false);
    expect(page.data.invalidText).toBe('该邀请已过期');
    expect(page.data.invalidTitle).toBe('周六队内赛');
    expect(page.data.invalidWhen).toBe('2026/12/19 周六 16:00–18:00');
    expect(page.data.invalidSeason).toBe('2026赛季第52场（累计209场）');
    expect(page.data.invalidWhere).toBe('聚龙足球场');
    expect(page.data.invalidMeta).toBe('邀请人 测试后卫01 · 有效期至 2026/12/15 21:37');
    expect('invalidStamp' in page.data).toBe(false);
  });

  it('接受时命中 404 会清空旧票头并展示不存在说明', async () => {
    const { ApiError } = await import('../miniprogram/utils/request');
    const { NOT_FOUND } = await import('../miniprogram/utils/api-errors');
    mocks.fetchInvite.mockResolvedValue(
      expiredMatchInvite({ status: 0, statusLabel: 'ACTIVE', exhausted: false }),
    );
    mocks.acceptInvite.mockRejectedValue(new ApiError(NOT_FOUND, 'not found', 404));

    const page = pageInstance();
    page.onLoad({ token: 'EXPIRED-MATCH' });
    await page.load();
    await page.accept();

    expect(page.data.notFound).toBe(true);
    expect(page.data.invalidTitle).toBe('云河FC');
    expect(page.data.invalidWhen).toBe('这条邀请不存在或已被删除');
    expect(page.data.invalidSeason).toBe('');
    expect(page.data.invalidMeta).toBe('');
  });
});

describe('MP13 活动邀请', () => {
  function activityInvite(patch: Partial<InviteLanding> = {}): InviteLanding {
    return expiredMatchInvite({
      type: 2,
      typeLabel: 'ACTIVITY',
      matchId: null,
      match: null,
      activityId: 9001,
      activity: {
        id: 9001,
        title: '赛季收官聚餐',
        type: 0,
        typeLabel: 'DINNER',
        startAt: '2026-12-06T18:30:00+08:00',
        endAt: '2026-12-06T21:00:00+08:00',
        signupDeadline: '2026-12-04T20:00:00+08:00',
        capacity: 20,
        signupCount: 12,
        location: '老地方火锅',
        status: 0,
        statusLabel: 'SIGNUP_OPEN',
      },
      ...patch,
    });
  }

  it('展示活动信息并跳转活动详情', async () => {
    mocks.fetchInvite.mockResolvedValue(
      activityInvite({ status: 0, statusLabel: 'ACTIVE', expiresAt: '2099-12-13T20:00:00+08:00' }),
    );
    const navigateTo = vi.fn();
    vi.stubGlobal('wx', { navigateTo });
    try {
      const page = pageInstance();
      page.onLoad({ token: 'ACTIVE-ACTIVITY' });
      await page.load();

      expect(page.data.isActivityInvite).toBe(true);
      expect(page.data.usable).toBe(true);
      expect((page.data.activityView as { title: string }).title).toBe('赛季收官聚餐');
      page.goActivity();
      expect(navigateTo).toHaveBeenCalledWith({ url: '/pages/activity-detail/index?id=9001' });
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('过期活动邀请展示失效票根', async () => {
    mocks.fetchInvite.mockResolvedValue(activityInvite({ status: 2, statusLabel: 'EXPIRED' }));

    const page = pageInstance();
    page.onLoad({ token: 'EXPIRED-ACTIVITY' });
    await page.load();

    expect(page.data.usable).toBe(false);
    expect(page.data.invalidText).toBe('该邀请已过期');
    expect(page.data.invalidTitle).toBe('赛季收官聚餐');
    expect(page.data.invalidWhen).toContain('2026/12/06 周日');
    expect(page.data.invalidSeason).toBe('聚餐');
    expect(page.data.invalidWhere).toBe('老地方火锅');
  });
});
