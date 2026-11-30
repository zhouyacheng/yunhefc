/**
 * Web/Admin 分页 Feed module（纯 core，内部 seam）。
 * 页码替换取向：代次丢弃、key 切换清空并自动 load、失败保留旧 items 写 error。
 * 与小程序 utils/paged-feed.ts 为两端独立实现（ADR 0003），失败口径同构。
 * 不含 append/loadMore、silent 刷新与非分页详情加载。
 */
import type { Page } from './api';

export interface PagedFeedState<T> {
  key: string;
  items: T[];
  page: number;
  pageSize: number;
  totalPages: number;
  total: number;
  loading: boolean;
  loaded: boolean;
  error: string;
}

export interface PagedFeedFetchInput {
  key: string;
  page: number;
  pageSize: number;
}

export interface PagedFeedOptions<T> {
  fetchPage: (input: PagedFeedFetchInput) => Promise<Page<T>>;
  onChange: (state: PagedFeedState<T>) => void;
  /** 缺省 ''；key 由页面从 scope/筛选派生。 */
  initialKey?: string;
  /** 缺省 10。 */
  pageSize?: number;
  /** setPageSize 白名单；缺省 [10, 20, 50, 100]。 */
  pageSizes?: number[];
  /** 加载失败兜底文案；缺省为通用提示。 */
  errorText?: string;
}

export interface PagedFeedUpdateOptions {
  /** total 只允许增量；totalPages 由 module 按 total/pageSize 重算。 */
  totalDelta?: number;
}

export interface PagedFeedLocateOptions {
  pageSize: number;
  maxPages: number;
}

export interface PagedFeed<T> {
  readonly state: PagedFeedState<T>;
  /** 重取当前页（写后刷新/重试口径）；保留旧 items，失败保留并写 error。 */
  reload(): Promise<void>;
  /** 回第 1 页强制取数（当前即第 1 页也刷新）；创建后新行排首位的刷新口径。 */
  reloadFromFirst(): Promise<void>;
  /** 上界夹到 totalPages；非法（<1）与未变页码 no-op；页码乐观提交，失败不回滚。 */
  setPage(page: number): Promise<void>;
  /** 白名单外与同值 no-op；变更回第 1 页并按新尺寸取数。 */
  setPageSize(pageSize: number): Promise<void>;
  /** key 变化时清空并自动加载第 1 页；同 key no-op。 */
  setKey(key: string): void;
  /** 筛选 token 重置口径：key 变更走 setKey；同 key 回第 1 页强制刷新。 */
  refreshKey(key: string): Promise<void>;
  /** 以 transform 换新 items；page/pageSize/totalPages 仍归 module。 */
  update(transform: (items: T[]) => T[], options?: PagedFeedUpdateOptions): void;
  /** 静默跨页查找；命中时整体替换 state，未命中返回 null 且 items/cursor 不变。 */
  locate(predicate: (item: T) => boolean, options: PagedFeedLocateOptions): Promise<T | null>;
  /** 作废代次并静默后续 onChange；之后所有操作 no-op。 */
  dispose(): void;
}

const DEFAULT_ERROR_TEXT = '加载失败，请稍后重试';
const DEFAULT_PAGE_SIZES = [10, 20, 50, 100];

function totalPagesOf(total: number, pageSize: number): number {
  return total === 0 ? 0 : Math.ceil(total / pageSize);
}

/**
 * 与 api-client describeError 同口径：业务错误展示 message，其余用兜底文案。
 * 结构判定（带数字 code 的对象）而非 instanceof ApiError——依赖方向 api-client→shared
 * 不可反转；结构化入参（如测试 fixture）因此也能透出 message。
 */
function describeFailure(caught: unknown, fallback: string): string {
  if (caught !== null && typeof caught === 'object') {
    const candidate = caught as { code?: unknown; message?: unknown };
    if (
      typeof candidate.code === 'number' &&
      typeof candidate.message === 'string' &&
      candidate.message
    ) {
      return candidate.message;
    }
  }
  return fallback;
}

export function emptyPagedFeedState<T>(key: string, pageSize = 10): PagedFeedState<T> {
  return {
    key,
    items: [],
    page: 1,
    pageSize,
    totalPages: 0,
    total: 0,
    loading: false,
    loaded: false,
    error: '',
  };
}

export function createPagedFeed<T>(options: PagedFeedOptions<T>): PagedFeed<T> {
  const {
    fetchPage,
    onChange,
    initialKey = '',
    pageSize: initialPageSize = 10,
    pageSizes = DEFAULT_PAGE_SIZES,
    errorText = DEFAULT_ERROR_TEXT,
  } = options;
  let state = emptyPagedFeedState<T>(initialKey, initialPageSize);
  let generation = 0;
  let disposed = false;

  function setState(next: PagedFeedState<T>): void {
    state = next;
    if (!disposed) {
      onChange(state);
    }
  }

  function patch(partial: Partial<PagedFeedState<T>>): void {
    setState({ ...state, ...partial });
  }

  async function fetchPageAt(page: number): Promise<void> {
    if (disposed) {
      return;
    }
    const seq = ++generation;
    const key = state.key;
    const pageSize = state.pageSize;
    patch({ loading: true, error: '', page });
    try {
      const result = await fetchPage({ key, page, pageSize });
      if (seq !== generation || disposed) {
        return;
      }
      setState({
        ...state,
        items: result.items,
        page: result.page,
        total: result.total,
        totalPages: result.totalPages,
        loading: false,
        loaded: true,
        error: '',
      });
    } catch (caught) {
      if (seq !== generation || disposed) {
        return;
      }
      patch({ loading: false, loaded: true, error: describeFailure(caught, errorText) });
    }
  }

  async function reload(): Promise<void> {
    await fetchPageAt(state.page);
  }

  async function reloadFromFirst(): Promise<void> {
    await fetchPageAt(1);
  }

  async function refreshKey(key: string): Promise<void> {
    if (disposed) {
      return;
    }
    if (key !== state.key) {
      setKey(key);
      return;
    }
    await reloadFromFirst();
  }

  async function setPage(next: number): Promise<void> {
    if (disposed || !Number.isFinite(next) || next < 1) {
      return;
    }
    const floored = Math.floor(next);
    const target = state.totalPages > 0 ? Math.min(floored, state.totalPages) : floored;
    if (target === state.page) {
      return;
    }
    await fetchPageAt(target);
  }

  async function setPageSize(next: number): Promise<void> {
    if (disposed || !pageSizes.includes(next) || next === state.pageSize) {
      return;
    }
    patch({ pageSize: next });
    await fetchPageAt(1);
  }

  function setKey(key: string): void {
    if (disposed || key === state.key) {
      return;
    }
    generation += 1;
    setState(emptyPagedFeedState<T>(key, state.pageSize));
    void fetchPageAt(1);
  }

  function update(transform: (items: T[]) => T[], updateOptions?: PagedFeedUpdateOptions): void {
    if (disposed) {
      return;
    }
    const items = transform(state.items).slice();
    const total = Math.max(0, state.total + (updateOptions?.totalDelta ?? 0));
    setState({
      ...state,
      items,
      total,
      totalPages: totalPagesOf(total, state.pageSize),
      loaded: true,
      error: '',
    });
  }

  async function locate(
    predicate: (item: T) => boolean,
    locateOptions: PagedFeedLocateOptions,
  ): Promise<T | null> {
    if (disposed || locateOptions.maxPages < 1) {
      return null;
    }
    // 作废在途 reload/setPage：定位命中后它们不能让旧页覆盖新 state。
    const seq = ++generation;
    const key = state.key;
    try {
      for (let page = 1; page <= locateOptions.maxPages; page += 1) {
        const result = await fetchPage({ key, page, pageSize: locateOptions.pageSize });
        if (seq !== generation || disposed) {
          return null;
        }
        const found = result.items.find(predicate);
        if (found) {
          setState({
            ...state,
            items: result.items,
            page: result.page,
            pageSize: locateOptions.pageSize,
            totalPages: result.totalPages,
            total: result.total,
            loading: false,
            loaded: true,
            error: '',
          });
          return found;
        }
        if (page >= result.totalPages) {
          break;
        }
      }
    } catch {
      if (seq !== generation || disposed) {
        return null;
      }
    }
    // locate 作废了在途加载；若它把 loading 留在 true，这里只清瞬时标志。
    if (seq === generation && !disposed && state.loading) {
      patch({ loading: false });
    }
    return null;
  }

  function dispose(): void {
    disposed = true;
    generation += 1;
  }

  return {
    get state() {
      return state;
    },
    reload,
    reloadFromFirst,
    setPage,
    setPageSize,
    setKey,
    refreshKey,
    update,
    locate,
    dispose,
  };
}
