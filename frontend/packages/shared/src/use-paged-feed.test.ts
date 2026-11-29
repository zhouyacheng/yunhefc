import { effectScope } from 'vue';
import { describe, expect, it, vi } from 'vitest';

import type { Page } from './api';
import type { PagedFeedFetchInput } from './paged-feed';
import { usePagedFeed } from './use-paged-feed';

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
  options?: { initialKey?: string; pageSize?: number; pageSizes?: number[] },
) {
  const scope = effectScope();
  const feed = scope.run(() => usePagedFeed<Item>({ fetchPage, ...options }))!;
  return { scope, feed };
}

describe('usePagedFeed', () => {
  it('reactive state 镜像 core：reload 后 refs 可读', async () => {
    const fetchPage = vi.fn().mockResolvedValue(pageOf([{ id: 1 }], 25));
    const { scope, feed } = setup(fetchPage);

    await feed.reload();

    expect(feed.items.value).toEqual([{ id: 1 }]);
    expect(feed.total.value).toBe(25);
    expect(feed.totalPages.value).toBe(3);
    expect(feed.loading.value).toBe(false);
    expect(feed.loaded.value).toBe(true);
    scope.stop();
  });

  it('setKey 经 composable 触发清空与新 key 取数', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ key }: PagedFeedFetchInput) =>
        pageOf([{ id: Number(key) }], 1),
      );
    const { scope, feed } = setup(fetchPage, { initialKey: '1' });

    await feed.reload();
    feed.setKey('2');
    expect(feed.items.value).toEqual([]);
    await vi.waitFor(() => expect(feed.loaded.value).toBe(true));

    expect(fetchPage).toHaveBeenLastCalledWith({ key: '2', page: 1, pageSize: 10 });
    expect(feed.items.value).toEqual([{ id: 2 }]);
    expect(feed.key.value).toBe('2');
    scope.stop();
  });

  it('setPageSize 回第 1 页并经 refs 暴露', async () => {
    const fetchPage = vi
      .fn()
      .mockImplementation(async ({ page, pageSize }: PagedFeedFetchInput) =>
        pageOf([{ id: page }], 60, page, pageSize),
      );
    const { scope, feed } = setup(fetchPage);

    await feed.reload();
    await feed.setPage(2);
    await feed.setPageSize(20);

    expect(feed.page.value).toBe(1);
    expect(feed.pageSize.value).toBe(20);
    scope.stop();
  });

  it('scope.stop 自动 dispose：晚到响应不写入', async () => {
    let resolveLoad!: (value: Page<Item>) => void;
    const fetchPage = vi.fn().mockImplementation(
      () =>
        new Promise<Page<Item>>((resolve) => {
          resolveLoad = resolve;
        }),
    );
    const { scope, feed } = setup(fetchPage);

    const pending = feed.reload();
    scope.stop();
    resolveLoad(pageOf([{ id: 9 }], 1));
    await pending;

    expect(feed.items.value).toEqual([]);
  });
});
