import { describe, expect, it, vi } from 'vitest';

import type { Page } from './api';
import {
  createPagedFeed,
  emptyPagedFeedState,
  type PagedFeedFetchInput,
  type PagedFeedState,
} from './paged-feed';

interface Item {
  id: number;
}

function pageOf(items: Item[], total: number, page = 1, pageSize = 10): Page<Item> {
  return {
    items,
    total,
    page,
    pageSize,
    totalPages: total === 0 ? 0 : Math.ceil(total / pageSize),
  };
}

function setup(
  fetchPage: (input: PagedFeedFetchInput) => Promise<Page<Item>>,
  options?: { initialKey?: string; pageSize?: number; pageSizes?: number[]; errorText?: string },
) {
  const snapshots: PagedFeedState<Item>[] = [];
  const feed = createPagedFeed<Item>({
    fetchPage,
    onChange: (state) => snapshots.push(state),
    ...options,
  });
  return { feed, snapshots };
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

describe('createPagedFeed', () => {
  it('reload 写入 items/page/total/totalPages 并置 loaded', async () => {
    const fetchPage = vi.fn().mockResolvedValue(pageOf([{ id: 1 }], 25));
    const { feed } = setup(fetchPage);

    await feed.reload();

    expect(fetchPage).toHaveBeenCalledWith({ key: '', page: 1, pageSize: 10 });
    expect(feed.state.items).toEqual([{ id: 1 }]);
    expect(feed.state.total).toBe(25);
    expect(feed.state.totalPages).toBe(3);
    expect(feed.state.loaded).toBe(true);
    expect(feed.state.loading).toBe(false);
    expect(feed.state.error).toBe('');
  });

  it('reload 重取当前页而非回第 1 页', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ page }: PagedFeedFetchInput) =>
        pageOf([{ id: page }], 25, page),
      );
    const { feed } = setup(fetchPage);

    await feed.setPage(2);
    await feed.reload();

    expect(fetchPage).toHaveBeenLastCalledWith({ key: '', page: 2, pageSize: 10 });
    expect(feed.state.page).toBe(2);
  });

  it('竞态：迟到响应被代次丢弃', async () => {
    const first = deferred<Page<Item>>();
    const second = deferred<Page<Item>>();
    const fetchPage = vi
      .fn()
      .mockReturnValueOnce(first.promise)
      .mockReturnValueOnce(second.promise);
    const { feed } = setup(fetchPage);

    const pendingFirst = feed.reload();
    const pendingSecond = feed.reload();
    second.resolve(pageOf([{ id: 2 }], 1));
    await pendingSecond;
    first.resolve(pageOf([{ id: 1 }], 1));
    await pendingFirst;

    expect(feed.state.items).toEqual([{ id: 2 }]);
    expect(feed.state.loading).toBe(false);
  });

  it('失败保留旧 items 并写 error；业务错误展示 message', async () => {
    const fetchPage = vi
      .fn()
      .mockResolvedValueOnce(pageOf([{ id: 1 }], 1))
      .mockRejectedValueOnce({ code: 50001, message: '投票列表炸了' });
    const { feed } = setup(fetchPage, { errorText: '兜底文案' });

    await feed.reload();
    await feed.reload();

    expect(feed.state.items).toEqual([{ id: 1 }]);
    expect(feed.state.error).toBe('投票列表炸了');
    expect(feed.state.loading).toBe(false);
    expect(feed.state.loaded).toBe(true);
  });

  it('失败时非业务异常使用兜底文案', async () => {
    const fetchPage = vi.fn().mockRejectedValue(new Error('network down'));
    const { feed } = setup(fetchPage, { errorText: '投票加载失败，请稍后重试' });

    await feed.reload();

    expect(feed.state.error).toBe('投票加载失败，请稍后重试');
    expect(feed.state.items).toEqual([]);
  });

  it('setKey 清空并自动加载第 1 页；同 key no-op', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ key, page }: PagedFeedFetchInput) =>
        pageOf([{ id: Number(key) || page }], 30, page),
      );
    const { feed } = setup(fetchPage, { initialKey: '0' });

    await feed.reload();
    await feed.setPage(2);
    const callsBefore = fetchPage.mock.calls.length;

    feed.setKey('1');
    expect(feed.state.items).toEqual([]);
    expect(feed.state.page).toBe(1);
    expect(feed.state.loaded).toBe(false);
    await vi.waitFor(() => expect(feed.state.loaded).toBe(true));
    expect(fetchPage).toHaveBeenLastCalledWith({ key: '1', page: 1, pageSize: 10 });

    feed.setKey('1');
    expect(fetchPage.mock.calls.length).toBe(callsBefore + 1);
  });

  it('setPage 上界夹到 totalPages，非法与未变页码 no-op', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ page }: PagedFeedFetchInput) =>
        pageOf([{ id: page }], 25, page),
      );
    const { feed } = setup(fetchPage);

    await feed.reload();
    const callsAfterLoad = fetchPage.mock.calls.length;

    await feed.setPage(9);
    expect(feed.state.page).toBe(3);
    expect(fetchPage).toHaveBeenLastCalledWith({ key: '', page: 3, pageSize: 10 });

    await feed.setPage(3);
    expect(fetchPage.mock.calls.length).toBe(callsAfterLoad + 1);

    await feed.setPage(0);
    expect(fetchPage.mock.calls.length).toBe(callsAfterLoad + 1);
  });

  it('setPageSize 白名单外 no-op；变更回第 1 页并按新尺寸取数', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ page, pageSize }: PagedFeedFetchInput) =>
        pageOf([{ id: page }], 60, page, pageSize),
      );
    const { feed } = setup(fetchPage);

    await feed.reload();
    await feed.setPage(2);
    const callsBefore = fetchPage.mock.calls.length;

    await feed.setPageSize(15);
    expect(fetchPage.mock.calls.length).toBe(callsBefore);
    expect(feed.state.pageSize).toBe(10);

    await feed.setPageSize(20);
    expect(fetchPage).toHaveBeenLastCalledWith({ key: '', page: 1, pageSize: 20 });
    expect(feed.state.page).toBe(1);
    expect(feed.state.pageSize).toBe(20);

    await feed.setPageSize(20);
    expect(fetchPage.mock.calls.length).toBe(callsBefore + 1);
  });

  it('reloadFromFirst 从第 2 页回第 1 页；当前即第 1 页也强制重取', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ page }: PagedFeedFetchInput) =>
        pageOf([{ id: page }], 25, page),
      );
    const { feed } = setup(fetchPage);

    await feed.setPage(2);
    await feed.reloadFromFirst();
    expect(feed.state.page).toBe(1);

    const callsBefore = fetchPage.mock.calls.length;
    await feed.reloadFromFirst();
    expect(fetchPage.mock.calls.length).toBe(callsBefore + 1);
    expect(fetchPage).toHaveBeenLastCalledWith({ key: '', page: 1, pageSize: 10 });
  });

  it('refreshKey：key 变更清空重取；同 key 回第 1 页强制刷新', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ key, page }: PagedFeedFetchInput) =>
        pageOf([{ id: Number(key) || page }], 30, page),
      );
    const { feed } = setup(fetchPage, { initialKey: 'a' });

    await feed.reload();
    await feed.setPage(2);
    feed.setKey('b');
    await vi.waitFor(() => expect(feed.state.loaded).toBe(true));
    expect(feed.state.key).toBe('b');
    expect(feed.state.page).toBe(1);

    const callsBefore = fetchPage.mock.calls.length;
    await feed.refreshKey('b');
    expect(fetchPage.mock.calls.length).toBe(callsBefore + 1);
    expect(fetchPage).toHaveBeenLastCalledWith({ key: 'b', page: 1, pageSize: 10 });
  });

  it('update 以 transform 换新 items，totalDelta 重算 totalPages', async () => {
    const fetchPage = vi.fn().mockResolvedValue(pageOf([{ id: 1 }, { id: 2 }], 11));
    const { feed } = setup(fetchPage);
    await feed.reload();

    feed.update((items) => items.filter((item) => item.id !== 2), { totalDelta: -1 });

    expect(feed.state.items).toEqual([{ id: 1 }]);
    expect(feed.state.total).toBe(10);
    expect(feed.state.totalPages).toBe(1);
    expect(feed.state.error).toBe('');
  });

  it('locate 命中整体替换 state 并作废在途 reload', async () => {
    const inflight = deferred<Page<Item>>();
    const fetchPage = vi
      .fn()
      .mockReturnValueOnce(inflight.promise)
      .mockImplementation(async ({ page, pageSize }: PagedFeedFetchInput) =>
        pageOf([{ id: page * 100 }], 300, page, pageSize),
      );
    const { feed } = setup(fetchPage);

    const pendingReload = feed.reload();
    const found = await feed.locate((item) => item.id === 200, { pageSize: 100, maxPages: 5 });
    inflight.resolve(pageOf([{ id: 999 }], 1));
    await pendingReload;

    expect(found).toEqual({ id: 200 });
    expect(feed.state.items).toEqual([{ id: 200 }]);
    expect(feed.state.pageSize).toBe(100);
    expect(feed.state.page).toBe(2);
  });

  it('locate 未命中返回 null 且 items 不变', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ page, pageSize }: PagedFeedFetchInput) =>
        pageOf([{ id: page }], 20, page, pageSize),
      );
    const { feed } = setup(fetchPage);
    await feed.reload();

    const found = await feed.locate((item) => item.id === 999, { pageSize: 100, maxPages: 5 });

    expect(found).toBeNull();
    expect(feed.state.items).toEqual([{ id: 1 }]);
    expect(feed.state.loading).toBe(false);
  });

  it('dispose 后操作 no-op、onChange 静默、在途响应丢弃', async () => {
    const inflight = deferred<Page<Item>>();
    const fetchPage = vi.fn().mockReturnValue(inflight.promise);
    const { feed, snapshots } = setup(fetchPage);

    const pending = feed.reload();
    feed.dispose();
    const countAtDispose = snapshots.length;
    inflight.resolve(pageOf([{ id: 1 }], 1));
    await pending;
    await feed.reload();
    feed.setKey('x');
    feed.update((items) => items);

    expect(snapshots.length).toBe(countAtDispose);
    expect(feed.state.items).toEqual([]);
    expect(fetchPage).toHaveBeenCalledTimes(1);
  });

  it('emptyPagedFeedState 缺省第 1 页、pageSize 10、未加载', () => {
    expect(emptyPagedFeedState<Item>('k')).toEqual({
      key: 'k',
      items: [],
      page: 1,
      pageSize: 10,
      totalPages: 0,
      total: 0,
      loading: false,
      loaded: false,
      error: '',
    });
  });
});
