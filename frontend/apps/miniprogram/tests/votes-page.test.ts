import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { AuthUser, Page, VoteSummary } from '../miniprogram/types/api';
import type { PagedFeedState } from '../miniprogram/utils/paged-feed';
import type { VoteCardView } from '../miniprogram/utils/vote';
import { invalidate } from '../miniprogram/utils/invalidation';

const mocks = vi.hoisted(() => ({
  sessionReady: vi.fn(),
  getUser: vi.fn(),
  getPermissions: vi.fn(),
  listVotes: vi.fn(),
  hideShareMenu: vi.fn(),
  showToast: vi.fn(),
  navigateTo: vi.fn(),
  stopPullDownRefresh: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  listVotes: mocks.listVotes,
}));

vi.mock('../miniprogram/utils/session', () => ({
  sessionReady: mocks.sessionReady,
  getUser: mocks.getUser,
  getPermissions: mocks.getPermissions,
}));

const user: AuthUser = {
  id: 7,
  name: '张三',
  phoneMasked: '139****0000',
  status: 1,
  statusLabel: 'ACTIVE',
  roles: ['PLAYER'],
  createdAt: '2026-11-01T10:00:00+08:00',
  wechatBound: true,
};

function summary(id: number, overrides: Partial<VoteSummary> = {}): VoteSummary {
  return {
    id,
    title: `投票 ${id}`,
    status: 0,
    statusLabel: 'ONGOING',
    deadlineAt: '2026-12-02T20:00:00+08:00',
    maxChoices: 1,
    optionCount: 3,
    votedCount: 5,
    eligibleCount: 18,
    closed: false,
    balloted: false,
    ballotState: 0,
    ballotStateLabel: 'NOT_VOTED',
    ...overrides,
  };
}

function pageOf(items: VoteSummary[], total = items.length): Page<VoteSummary> {
  return { items, page: 1, pageSize: 10, total, totalPages: total > 0 ? 1 : 0 };
}

interface TestPage {
  data: {
    access: string;
    scope: string;
    emptyText: string;
    feed: PagedFeedState<VoteCardView>;
  };
  booted: boolean;
  setData(patch: Record<string, unknown>): void;
  onLoad(): void;
  onShow(): void;
  onReachBottom(): void;
  boot(silent: boolean): Promise<void>;
  selectScope(event: { currentTarget: { dataset: { scope: unknown } } }): void;
  retry(): void;
  goDetail(event: { currentTarget: { dataset: { id: number } } }): void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/votes/index');
});

beforeEach(() => {
  mocks.sessionReady.mockReset();
  mocks.getUser.mockReset();
  mocks.getPermissions.mockReset();
  mocks.listVotes.mockReset();
  mocks.navigateTo.mockReset();
  mocks.sessionReady.mockResolvedValue(user);
  mocks.getUser.mockReturnValue(user);
  mocks.getPermissions.mockReturnValue(['vote:view:any']);
  mocks.listVotes.mockResolvedValue(pageOf([]));
  vi.stubGlobal('wx', {
    hideShareMenu: mocks.hideShareMenu,
    showToast: mocks.showToast,
    navigateTo: mocks.navigateTo,
    stopPullDownRefresh: mocks.stopPullDownRefresh,
  });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function pageInstance(): TestPage {
  const config = pageConfig as unknown as Record<string, unknown> & {
    data: Record<string, unknown>;
  };
  const page = Object.create(config) as TestPage;
  page.data = { ...config.data } as TestPage['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

/** 走真实 onLoad 生命周期：模块级 feed 每次重建，避免跨用例复用已加载状态。 */
async function bootedPage(): Promise<TestPage> {
  const page = pageInstance();
  page.onLoad();
  await vi.waitFor(() => expect(page.booted).toBe(true));
  return page;
}

describe('MP17 列表门禁（02 §2.3）', () => {
  it('未登录/待审核/外挂不请求列表', async () => {
    mocks.getUser.mockReturnValue(null);
    const guest = pageInstance();
    guest.onLoad();
    await vi.waitFor(() => expect(guest.data.access).toBe('guest'));

    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    pending.onLoad();
    await vi.waitFor(() => expect(pending.data.access).toBe('pending'));

    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue([]);
    const blocked = pageInstance();
    blocked.onLoad();
    await vi.waitFor(() => expect(blocked.data.access).toBe('blocked'));

    expect(mocks.listVotes).not.toHaveBeenCalled();
  });

  it('正式球员默认进行中范围并装饰卡片', async () => {
    mocks.listVotes.mockResolvedValue(
      pageOf([summary(1, { ballotState: 1, balloted: true }), summary(2)]),
    );
    const page = await bootedPage();

    expect(page.data.access).toBe('ok');
    expect(mocks.listVotes).toHaveBeenCalledWith({ scope: 0, page: 1, pageSize: 10 });
    expect(page.data.feed.items[0]).toMatchObject({
      id: 1,
      title: '投票 1',
      statusText: '进行中',
      ballotStateText: '已投',
    });
    expect(page.data.feed.items[1]?.ballotStateText).toBe('未投');
  });
});

describe('MP17 范围分段（PQ-15）', () => {
  it('切换已结束/全部映射 scope 1/2 并回到第 1 页', async () => {
    const page = await bootedPage();
    expect(mocks.listVotes).toHaveBeenCalledTimes(1);

    page.selectScope({ currentTarget: { dataset: { scope: 'finished' } } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(2));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({ scope: 1, page: 1, pageSize: 10 });
    expect(page.data.scope).toBe('finished');
    expect(page.data.emptyText).toBe('暂无已结束投票');

    page.selectScope({ currentTarget: { dataset: { scope: 'all' } } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(3));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({ scope: 2, page: 1, pageSize: 10 });
  });

  it('非法分段码忽略；当前范围失败时重复点击即重试', async () => {
    const page = await bootedPage();

    page.selectScope({ currentTarget: { dataset: { scope: 'history' } } });
    expect(page.data.scope).toBe('ongoing');
    expect(mocks.listVotes).toHaveBeenCalledTimes(1);

    page.selectScope({ currentTarget: { dataset: { scope: 'ongoing' } } });
    expect(mocks.listVotes).toHaveBeenCalledTimes(1);

    mocks.listVotes.mockRejectedValueOnce(new Error('网络异常'));
    page.retry();
    await vi.waitFor(() => expect(page.data.feed.error).not.toBe(''));
    mocks.listVotes.mockResolvedValue(pageOf([summary(3)]));
    page.selectScope({ currentTarget: { dataset: { scope: 'ongoing' } } });
    await vi.waitFor(() => expect(page.data.feed.items.length).toBe(1));
  });
});

describe('MP17 跨页失效与导航', () => {
  it('详情页投票后 onShow 重载；无失效保留分页缓存', async () => {
    const page = await bootedPage();
    expect(mocks.listVotes).toHaveBeenCalledTimes(1);

    page.onShow();
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(1));

    invalidate('votes');
    page.onShow();
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(2));
  });

  it('点击卡片进入详情', async () => {
    const page = await bootedPage();
    page.goDetail({ currentTarget: { dataset: { id: 9 } } });
    expect(mocks.navigateTo).toHaveBeenCalledWith({
      url: '/pages/vote-detail/index?id=9',
    });
  });

  it('上拉加载沿用当前范围', async () => {
    mocks.listVotes.mockImplementation(({ page }: { page: number }) =>
      Promise.resolve({
        items: [summary(page)],
        page,
        pageSize: 10,
        total: 25,
        totalPages: 3,
      }),
    );
    const page = await bootedPage();
    await vi.waitFor(() => expect(page.data.feed.items.length).toBe(1));
    page.onReachBottom();
    await vi.waitFor(() => expect(page.data.feed.items.length).toBe(2));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({ scope: 0, page: 2, pageSize: 10 });
    expect(page.data.feed.items.map((item) => item.id)).toEqual([1, 2]);
  });
});
