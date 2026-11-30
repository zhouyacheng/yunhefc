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
  pageScrollTo: vi.fn(),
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
    createdAt: '2026-11-26T21:00:00+08:00',
    ...overrides,
  };
}

function pageOf(items: VoteSummary[], total = items.length): Page<VoteSummary> {
  return { items, page: 1, pageSize: 10, total, totalPages: total > 0 ? 1 : 0 };
}

interface TestPage {
  data: {
    access: string;
    statusIndex: number;
    month: string;
    startDate: string;
    endDate: string;
    rangeDraftStart: string;
    rangeDraftEnd: string;
    emptyText: string;
    feed: PagedFeedState<VoteCardView>;
  };
  setData(patch: Record<string, unknown>): void;
  onLoad(): void;
  onShow(): void;
  onReachBottom(): void;
  onStatusChange(event: { detail: { value: string } }): void;
  onMonthChange(event: { detail: { value: string } }): void;
  resetFilters(): void;
  confirmRange(): void;
  clearRange(): void;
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
    pageScrollTo: mocks.pageScrollTo,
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
  await vi.waitFor(() => expect(page.data.feed.loaded).toBe(true));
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

describe('MP17 状态筛选（P-180）', () => {
  it('默认进行中；切换已结束/已取消/全部映射 VOT-01 参数', async () => {
    const page = await bootedPage();
    expect(page.data.statusIndex).toBe(1);
    expect(page.data.emptyText).toBe('暂无进行中投票');

    // 状态下拉下标：0-全部、1-进行中、2-已结束、3-已取消。
    page.onStatusChange({ detail: { value: '2' } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(2));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({
      scope: 2,
      status: 1,
      page: 1,
      pageSize: 10,
    });
    expect(page.data.emptyText).toBe('暂无已结束投票');

    page.onStatusChange({ detail: { value: '3' } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(3));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({
      scope: 2,
      status: 2,
      page: 1,
      pageSize: 10,
    });
    expect(page.data.emptyText).toBe('暂无已取消投票');

    page.onStatusChange({ detail: { value: '0' } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(4));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({ scope: 2, page: 1, pageSize: 10 });
    expect(page.data.emptyText).toBe('暂无投票');
  });

  it('进行中加载失败可重试', async () => {
    const page = await bootedPage();

    mocks.listVotes.mockRejectedValueOnce(new Error('网络异常'));
    page.retry();
    await vi.waitFor(() => expect(page.data.feed.error).not.toBe(''));
    mocks.listVotes.mockResolvedValue(pageOf([summary(3)]));
    page.retry();
    await vi.waitFor(() => expect(page.data.feed.items.length).toBe(1));
  });
});

describe('MP17 筛选抽屉（P-178）', () => {
  it('状态/月份/自定义时间映射 VOT-01 参数并回到第 1 页', async () => {
    const page = await bootedPage();

    page.onStatusChange({ detail: { value: '2' } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(2));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({
      scope: 2,
      status: 1,
      page: 1,
      pageSize: 10,
    });
    expect(page.data.feed.key).toContain('status=1');

    page.onMonthChange({ detail: { value: '2099-03' } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(3));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({
      scope: 2,
      status: 1,
      month: '2099-03',
      page: 1,
      pageSize: 10,
    });
    expect(page.data.month).toBe('2099-03');
    expect(page.data.startDate).toBe('');

    page.setData({ rangeDraftStart: '2099-03-01', rangeDraftEnd: '2099-03-10' });
    page.confirmRange();
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(4));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({
      scope: 2,
      status: 1,
      startDate: '2099-03-01',
      endDate: '2099-03-10',
      page: 1,
      pageSize: 10,
    });
    expect(page.data.month).toBe('');
    expect(page.data.startDate).toBe('2099-03-01');
  });

  it('非法范围拦截并提示；重置恢复默认进行中', async () => {
    const page = await bootedPage();
    page.onStatusChange({ detail: { value: '3' } });
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(2));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({
      scope: 2,
      status: 2,
      page: 1,
      pageSize: 10,
    });

    page.setData({ rangeDraftStart: '2099-03-10', rangeDraftEnd: '2099-03-01' });
    page.confirmRange();
    expect(mocks.showToast).toHaveBeenCalledWith({
      title: '开始日期不能晚于结束日期',
      icon: 'none',
    });

    page.resetFilters();
    await vi.waitFor(() => expect(mocks.listVotes).toHaveBeenCalledTimes(3));
    expect(mocks.listVotes).toHaveBeenLastCalledWith({ scope: 0, page: 1, pageSize: 10 });
    expect(page.data.statusIndex).toBe(1);
    expect(page.data.emptyText).toBe('暂无进行中投票');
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
