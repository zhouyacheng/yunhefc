import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { MatchSummary, Page } from '../miniprogram/types/api';
import type { MatchCardView } from '../miniprogram/utils/match-view';
import type { PagerState } from '../miniprogram/utils/pager';

const mocks = vi.hoisted(() => ({
  listMatches: vi.fn(),
  showShareMenu: vi.fn(),
  pageScrollTo: vi.fn(),
  showToast: vi.fn(),
  stopPullDownRefresh: vi.fn(),
  navigateTo: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  listMatches: mocks.listMatches,
}));

interface TestPage {
  data: {
    pager: PagerState<MatchCardView>;
    form: {
      type: string;
      venue: string;
      status: string;
      month: string;
      startDate: string;
      endDate: string;
    };
  };
  setData(patch: Record<string, unknown>): void;
  onLoad(): void;
  onPullDownRefresh(): void;
  fetchPage(page: number, mode: 'replace' | 'refresh'): Promise<void>;
  applyFilters(form: TestPage['data']['form']): void;
  resetFilters(): void;
  goToPage(event: { currentTarget: { dataset: { page: number } } }): void;
  onPageSizeChange(event: { detail: { value: string } }): void;
  retry(): void;
  goDetail(event: { currentTarget: { dataset: { id: number } } }): void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/schedule/index');
});

beforeEach(() => {
  for (const mock of Object.values(mocks)) {
    mock.mockReset();
  }
  mocks.listMatches.mockResolvedValue(pageOf([]));
  mocks.pageScrollTo.mockResolvedValue(undefined);
  vi.stubGlobal('wx', {
    showShareMenu: mocks.showShareMenu,
    pageScrollTo: mocks.pageScrollTo,
    showToast: mocks.showToast,
    stopPullDownRefresh: mocks.stopPullDownRefresh,
    navigateTo: mocks.navigateTo,
  });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function matchOf(id: number): MatchSummary {
  return {
    id,
    title: `比赛 ${id}`,
    type: 1,
    typeLabel: 'INTERNAL',
    startAt: `2026-12-${String(id).padStart(2, '0')}T10:00:00+08:00`,
    endAt: `2026-12-${String(id).padStart(2, '0')}T12:00:00+08:00`,
    venue: '聚龙足球场',
    season: '2026',
    homeTeamName: '橙队',
    awayTeamName: '兰队',
    scoreHome: null,
    scoreAway: null,
    status: 0,
    statusLabel: 'SIGNUP_OPEN',
    totalMatchNo: id,
    seasonMatchNo: id,
    capacity: 30,
    guestCapacity: 4,
    waitlistCapacity: 2,
    confirmedCount: 0,
    guestCount: 0,
    waitlistCount: 0,
  };
}

function pageOf(
  items: MatchSummary[],
  page = 1,
  pageSize = 10,
  total = items.length,
): Page<MatchSummary> {
  return { items, page, pageSize, total, totalPages: total > 0 ? Math.ceil(total / pageSize) : 0 };
}

function pageInstance(): TestPage {
  const config = pageConfig as unknown as Record<string, unknown> & {
    data: Record<string, unknown>;
  };
  const page = Object.create(config) as TestPage;
  page.data = { ...config.data } as TestPage['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

async function bootedPage(): Promise<TestPage> {
  const page = pageInstance();
  page.onLoad();
  await vi.waitFor(() => expect(page.data.pager.loaded).toBe(true));
  return page;
}

const filteredForm = {
  type: '',
  venue: '',
  status: '4',
  month: '',
  startDate: '',
  endDate: '',
};

describe('MP03 比赛分页', () => {
  it('首屏请求第 1 页并生成页码', async () => {
    mocks.listMatches.mockResolvedValue(pageOf([matchOf(1)], 1, 10, 12));
    const page = await bootedPage();

    expect(mocks.listMatches).toHaveBeenCalledWith({
      filters: expect.objectContaining({ type: null, status: null, venue: '' }),
      page: 1,
      pageSize: 10,
    });
    expect(page.data.pager.total).toBe(12);
    expect(page.data.pager.page).toBe(1);
    expect(page.data.pager.totalPages).toBe(2);
    expect(page.data.pager.pageNumbers).toEqual([1, 2]);
    expect(page.data.pager.items).toHaveLength(1);
  });

  it('点击页码请求对应页并回到顶部', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.page).toBe(2));

    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.any(Object),
      page: 2,
      pageSize: 10,
    });
    expect(page.data.pager.items[0]?.id).toBe(11);
    expect(page.data.pager.pageNumbers).toEqual([1, 2]);
    expect(mocks.pageScrollTo).toHaveBeenCalledWith({ scrollTop: 0 });
  });

  it('越界或当前页点击不重复请求', async () => {
    mocks.listMatches.mockResolvedValue(pageOf([matchOf(1)], 1, 10, 12));
    const page = await bootedPage();
    const calls = mocks.listMatches.mock.calls.length;

    page.goToPage({ currentTarget: { dataset: { page: 0 } } });
    page.goToPage({ currentTarget: { dataset: { page: 3 } } });
    page.goToPage({ currentTarget: { dataset: { page: 1 } } });

    expect(mocks.listMatches).toHaveBeenCalledTimes(calls);
  });

  it('切换每页条数回到第 1 页并重新请求', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 20, 12));
    const page = await bootedPage();

    page.onPageSizeChange({ detail: { value: '1' } });
    await vi.waitFor(() => expect(page.data.pager.pageSize).toBe(20));
    await vi.waitFor(() => expect(page.data.pager.loading).toBe(false));

    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.any(Object),
      page: 1,
      pageSize: 20,
    });
    expect(page.data.pager.pageSizeIndex).toBe(1);
    expect(page.data.pager.page).toBe(1);
  });

  it('筛选变化回到第 1 页；同筛选在第 1 页不重复请求', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([], 1, 10, 0));
    const page = await bootedPage();

    page.applyFilters(filteredForm);
    await vi.waitFor(() => expect(page.data.pager.total).toBe(0));

    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.objectContaining({ status: 4 }),
      page: 1,
      pageSize: 10,
    });
    expect(page.data.pager.page).toBe(1);
    expect(page.data.pager.pageNumbers).toEqual([]);

    const calls = mocks.listMatches.mock.calls.length;
    page.applyFilters(filteredForm);
    expect(mocks.listMatches).toHaveBeenCalledTimes(calls);
  });

  it('同筛选在第 2 页重复应用回到第 1 页', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.page).toBe(2));

    const applied = { type: '', venue: '', status: '', month: '', startDate: '', endDate: '' };
    page.applyFilters(applied);
    await vi.waitFor(() => expect(page.data.pager.page).toBe(1));
    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.any(Object),
      page: 1,
      pageSize: 10,
    });
  });

  it('默认筛选在第 2 页重置时回到第 1 页', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.page).toBe(2));

    page.resetFilters();
    await vi.waitFor(() => expect(page.data.pager.page).toBe(1));
    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.any(Object),
      page: 1,
      pageSize: 10,
    });
  });

  it('下拉刷新重载当前页并在结束后收起', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.page).toBe(2));
    const calls = mocks.listMatches.mock.calls.length;

    page.onPullDownRefresh();
    await vi.waitFor(() => expect(mocks.stopPullDownRefresh).toHaveBeenCalled());
    expect(mocks.listMatches).toHaveBeenCalledTimes(calls + 1);
    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.any(Object),
      page: 2,
      pageSize: 10,
    });
  });

  it('下拉刷新失败保留列表并展示错误与重试', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    mocks.listMatches.mockRejectedValueOnce(new Error('刷新失败'));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.page).toBe(2));
    page.onPullDownRefresh();
    await vi.waitFor(() => expect(page.data.pager.error).toBe('刷新失败'));

    expect(page.data.pager.items).toHaveLength(1);
    expect(page.data.pager.items[0]?.id).toBe(11);
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '刷新失败', icon: 'none' });

    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    page.retry();
    await vi.waitFor(() => expect(page.data.pager.error).toBe(''));
    expect(page.data.pager.page).toBe(2);
  });

  it('翻页失败后重试请求目标页', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockRejectedValueOnce(new Error('网络异常'));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.error).toBe('网络异常'));
    expect(page.data.pager.page).toBe(2);

    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    page.retry();
    await vi.waitFor(() => expect(page.data.pager.error).toBe(''));
    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.any(Object),
      page: 2,
      pageSize: 10,
    });
    expect(page.data.pager.items[0]?.id).toBe(11);
  });

  it('刷新结果超出总页数时收敛到末页', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([], 2, 10, 10));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 10));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.page).toBe(2));
    page.onPullDownRefresh();
    await vi.waitFor(() => expect(page.data.pager.page).toBe(1));

    expect(mocks.listMatches).toHaveBeenLastCalledWith({
      filters: expect.any(Object),
      page: 1,
      pageSize: 10,
    });
    expect(page.data.pager.total).toBe(10);
  });

  it('加载失败展示错误并可重试', async () => {
    mocks.listMatches.mockRejectedValueOnce(new Error('网络异常'));
    const page = await bootedPage();

    expect(page.data.pager.error).toBe('网络异常');
    expect(page.data.pager.items).toEqual([]);

    mocks.listMatches.mockResolvedValue(pageOf([matchOf(1)], 1, 10, 1));
    page.retry();
    await vi.waitFor(() => expect(page.data.pager.error).toBe(''));
    expect(page.data.pager.items).toHaveLength(1);
  });

  it('进入详情返回保留当前页与列表', async () => {
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(1)], 1, 10, 12));
    mocks.listMatches.mockResolvedValueOnce(pageOf([matchOf(11)], 2, 10, 12));
    const page = await bootedPage();

    page.goToPage({ currentTarget: { dataset: { page: 2 } } });
    await vi.waitFor(() => expect(page.data.pager.page).toBe(2));
    const calls = mocks.listMatches.mock.calls.length;

    page.goDetail({ currentTarget: { dataset: { id: 11 } } });
    expect(mocks.navigateTo).toHaveBeenCalledWith({
      url: '/pages/match-detail/index?id=11',
    });
    expect(page.data.pager.page).toBe(2);
    expect(page.data.pager.items[0]?.id).toBe(11);
    expect(mocks.listMatches).toHaveBeenCalledTimes(calls);
  });
});
