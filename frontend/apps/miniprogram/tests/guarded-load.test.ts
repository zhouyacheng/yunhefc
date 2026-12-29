import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import {
  createGuardedLoads,
  refreshGuard,
  type GuardedLoadSpec,
  type GuardedLoads,
} from '../miniprogram/utils/guarded-load';

const sessionReady = vi.hoisted(() => vi.fn());
vi.mock('../miniprogram/utils/session', () => ({ sessionReady }));

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

function recorder() {
  const patches: Array<Record<string, unknown>> = [];
  const callbacks: Array<(() => void) | undefined> = [];
  return {
    patches,
    callbacks,
    setData: (patch: Record<string, unknown>, callback?: () => void) => {
      patches.push(patch);
      callbacks.push(callback);
      callback?.();
    },
  };
}

function spec<T>(
  overrides: Partial<GuardedLoadSpec<T>> & Pick<GuardedLoadSpec<T>, 'fetch' | 'map'>,
): GuardedLoadSpec<T> {
  return { key: 'roster', errorText: '加载失败，请稍后重试', ...overrides };
}

describe('guarded load', () => {
  it('sets loading, applies the mapping and resets loading', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(spec({ fetch: async () => 7, map: (value) => ({ roster: value }) }));

    expect(calls.patches).toEqual([
      { rosterLoading: true, rosterError: '' },
      { roster: 7 },
      { rosterLoading: false },
    ]);
  });

  it('runs afterRender after the loading=false patch renders', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const seen: Array<Record<string, unknown> | undefined> = [];

    await loads.run(
      spec({
        fetch: async () => 7,
        map: (value) => ({ roster: value }),
        afterRender: () => {
          seen.push(calls.patches[calls.patches.length - 1]);
        },
      }),
    );

    expect(seen).toEqual([{ rosterLoading: false }]);
    expect(calls.callbacks[calls.callbacks.length - 1]).toEqual(expect.any(Function));
  });

  it('skips afterRender for superseded runs', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const first = deferred<number>();
    const second = deferred<number>();
    const afterRender = vi.fn();

    const firstRun = loads.run(
      spec({
        key: 'lineup',
        fetch: () => first.promise,
        map: (value) => ({ lineup: value }),
        afterRender,
      }),
    );
    const secondRun = loads.run(
      spec({
        key: 'lineup',
        fetch: () => second.promise,
        map: (value) => ({ lineup: value }),
        afterRender,
      }),
    );

    second.resolve(2);
    await secondRun;
    first.resolve(1);
    await firstRun;

    expect(afterRender).toHaveBeenCalledTimes(1);
  });

  it('merges the begin patch and clears previous errors', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: 'lineup',
        begin: { lineupSide: 1 },
        fetch: async () => 'board',
        map: (value) => ({ lineup: value }),
      }),
    );

    expect(calls.patches[0]).toEqual({ lineupSide: 1, lineupLoading: true, lineupError: '' });
  });

  it('writes the fallback patch plus the error message and resets loading', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: 'grouping',
        fallback: { grouping: null, groupingBoard: null },
        errorText: '分组加载失败，请稍后重试',
        fetch: async () => {
          throw new Error('网络异常');
        },
        map: () => ({ grouping: 'never' }),
      }),
    );

    expect(calls.patches).toEqual([
      { groupingLoading: true, groupingError: '' },
      { grouping: null, groupingBoard: null, groupingError: '网络异常' },
      { groupingLoading: false },
    ]);
  });

  it('falls back to the configured text for non-Error rejections', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: 'events',
        errorText: '事件加载失败，请稍后重试',
        fetch: () => Promise.reject('boom'),
        map: () => ({ events: 'never' }),
      }),
    );

    expect(calls.patches[1]).toEqual({ eventsError: '事件加载失败，请稍后重试' });
  });

  it('drops a late response when a newer run supersedes it', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const first = deferred<number>();
    const second = deferred<number>();

    const firstRun = loads.run(
      spec({ key: 'lineup', fetch: () => first.promise, map: (value) => ({ lineup: value }) }),
    );
    const secondRun = loads.run(
      spec({ key: 'lineup', fetch: () => second.promise, map: (value) => ({ lineup: value }) }),
    );

    second.resolve(2);
    await secondRun;
    first.resolve(1);
    await firstRun;

    expect(calls.patches).toEqual([
      { lineupLoading: true, lineupError: '' },
      { lineupLoading: true, lineupError: '' },
      { lineup: 2 },
      { lineupLoading: false },
    ]);
  });

  it('keeps the newest lineup side when responses arrive out of order', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const home = deferred<string>();
    const away = deferred<string>();

    const homeRun = loads.run(
      spec({
        key: 'lineup',
        begin: { lineupSide: 0 },
        fallback: { lineup: null },
        fetch: () => home.promise,
        map: (value) => ({ lineup: value }),
      }),
    );
    const awayRun = loads.run(
      spec({
        key: 'lineup',
        begin: { lineupSide: 1 },
        fallback: { lineup: null },
        fetch: () => away.promise,
        map: (value) => ({ lineup: value }),
      }),
    );

    away.resolve('away');
    await awayRun;
    home.resolve('home');
    await homeRun;

    expect(calls.patches).toEqual([
      { lineupSide: 0, lineupLoading: true, lineupError: '' },
      { lineupSide: 1, lineupLoading: true, lineupError: '' },
      { lineup: 'away' },
      { lineupLoading: false },
    ]);
  });

  it('applies each key fallback independently', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: 'roster',
        fallback: { roster: 'empty' },
        fetch: () => Promise.reject(new Error('名单加载失败')),
        map: () => ({ roster: 'never' }),
      }),
    );
    await loads.run(
      spec({
        key: 'lineup',
        fallback: { lineup: null },
        fetch: () => Promise.reject(new Error('阵容加载失败')),
        map: () => ({ lineup: 'never' }),
      }),
    );

    expect(calls.patches).toContainEqual({ roster: 'empty', rosterError: '名单加载失败' });
    expect(calls.patches).toContainEqual({ lineup: null, lineupError: '阵容加载失败' });
  });

  it('keeps loading true until the newest run settles', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const first = deferred<number>();
    const second = deferred<number>();

    const firstRun = loads.run(
      spec({ key: 'lineup', fetch: () => first.promise, map: (value) => ({ lineup: value }) }),
    );
    const secondRun = loads.run(
      spec({ key: 'lineup', fetch: () => second.promise, map: (value) => ({ lineup: value }) }),
    );

    first.resolve(1);
    await firstRun;
    expect(calls.patches).not.toContainEqual({ lineupLoading: false });

    second.resolve(2);
    await secondRun;
    expect(calls.patches[calls.patches.length - 1]).toEqual({ lineupLoading: false });
  });

  it('drops in-flight responses and errors after invalidateAll', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const pending = deferred<number>();

    const running = loads.run(
      spec({
        key: 'roster',
        fallback: { roster: [] },
        fetch: () => pending.promise,
        map: (value) => ({ roster: value }),
      }),
    );
    loads.invalidateAll();
    pending.reject(new Error('网络异常'));
    await running;

    expect(calls.patches).toEqual([{ rosterLoading: true, rosterError: '' }]);
  });

  it('runs after only for the current response', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const events: string[] = [];
    const pending = deferred<number>();

    const stale = loads.run(
      spec({
        key: 'events',
        fetch: () => pending.promise,
        map: () => ({}),
        after: () => events.push('stale'),
      }),
    );
    const fresh = loads.run(
      spec({
        key: 'events',
        fetch: async () => 2,
        map: () => ({}),
        after: () => events.push('fresh'),
      }),
    );
    await fresh;
    pending.resolve(1);
    await stale;

    expect(events).toEqual(['fresh']);
  });
});

describe('guarded load 字段约定', () => {
  it('空 key 写页面级 loading/error 字段', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: '',
        fetch: async () => 'ok',
        map: () => ({ rows: [1] }),
      }),
    );

    expect(calls.patches).toEqual([
      { loading: true, error: '' },
      { rows: [1] },
      { loading: false },
    ]);
  });

  it('begin 函数覆盖自动 loading（静默刷新保留旧内容不闪骨架）', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const data = { loading: false, error: '' };

    await loads.run(
      spec({
        key: '',
        begin: () => ({ loading: data.loading, error: data.error }),
        fetch: async () => 'ok',
        map: () => ({}),
      }),
    );

    expect(calls.patches[0]).toEqual({ loading: false, error: '' });
  });

  it('fallback 函数可顺带清理缓存变量', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const holder = { entries: [1, 2] };

    await loads.run(
      spec({
        key: '',
        fallback: () => {
          holder.entries = [];
          return { rows: [] };
        },
        fetch: () => Promise.reject(new Error('网络异常')),
        map: () => ({}),
      }),
    );

    expect(holder.entries).toEqual([]);
    expect(calls.patches[1]).toEqual({ rows: [], error: '网络异常' });
  });

  it('fail 返回补丁时原样写入，返回 null 走默认 fallback+error', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: 'detail',
        fallback: { detail: null },
        fetch: () => Promise.reject(new Error('未找到')),
        map: () => ({}),
        fail: (error) =>
          error instanceof Error && error.message === '未找到' ? { notFound: true } : null,
      }),
    );

    expect(calls.patches[1]).toEqual({ notFound: true });

    await loads.run(
      spec({
        key: 'detail',
        fallback: { detail: null },
        fetch: () => Promise.reject(new Error('网络异常')),
        map: () => ({}),
        fail: () => null,
      }),
    );

    expect(calls.patches[4]).toEqual({ detail: null, detailError: '网络异常' });
  });

  it('then 延迟合并不阻塞 loading 复位且受代次守卫', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const stats = deferred<Record<string, unknown> | null>();

    const running = loads.run(
      spec({
        key: 'players',
        fetch: async () => 'players',
        map: () => ({ players: 'players' }),
        then: () => stats.promise,
      }),
    );
    await running;
    expect(calls.patches).toEqual([
      { playersLoading: true, playersError: '' },
      { players: 'players' },
      { playersLoading: false },
    ]);

    // 新一轮启动后代次过期：旧的延迟合并不得覆盖。
    await loads.run(
      spec({ key: 'players', fetch: async () => 'fresh', map: () => ({ players: 'fresh' }) }),
    );
    stats.resolve({ players: 'stale-merge' });
    await Promise.resolve();
    expect(calls.patches.some((patch) => patch.players === 'stale-merge')).toBe(false);
  });

  it('then 命中最新代次时写入合并补丁', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: 'players',
        fetch: async () => 4,
        map: (value) => ({ players: value }),
        then: async (value) => ({ players: value * 2 }),
      }),
    );
    await vi.waitFor(() => expect(calls.patches.some((patch) => patch.players === 8)).toBe(true));
  });
});

describe('boot 门禁', () => {
  beforeEach(() => {
    sessionReady.mockReset();
    sessionReady.mockResolvedValue(null);
  });

  function accessSpec(afterCalls: string[] = []) {
    return {
      pending: { access: 'loading' },
      resolve: () => ({ access: 'ok' }),
      after: async () => {
        afterCalls.push('after');
      },
    } satisfies Parameters<GuardedLoads['boot']>[0];
  }

  it('pending → sessionReady → resolve', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.boot(accessSpec());

    expect(calls.patches).toEqual([{ access: 'loading' }, { access: 'ok' }]);
    expect(sessionReady).toHaveBeenCalledTimes(1);
  });

  it('refresh 在首帧就绪前 no-op，就绪后静默重跑（不写 pending）', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.refresh();
    expect(calls.patches).toEqual([]);

    await loads.boot(accessSpec());
    const before = calls.patches.length;
    await loads.refresh();

    expect(sessionReady).toHaveBeenCalledTimes(2);
    expect(calls.patches.slice(before)).toEqual([{ access: 'ok' }]);
  });

  it('after 收到 resolve 补丁且 boot 等待其完成', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const late = deferred<void>();
    let done = false;

    const running = loads.boot({
      resolve: () => ({ access: 'ok' }),
      after: async (patch) => {
        expect(patch).toEqual({ access: 'ok' });
        await late.promise;
        done = true;
      },
    });
    expect(done).toBe(false);
    late.resolve();
    await running;
    expect(done).toBe(true);
  });

  it('迟到的 boot 结果被更新的 boot 丢弃', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const slow = deferred<string>();
    sessionReady.mockImplementationOnce(() => slow.promise);

    const first = loads.boot({ resolve: () => ({ access: 'pending' }) });
    const second = loads.boot({ resolve: () => ({ access: 'ok' }) });
    await second;
    slow.resolve('late');
    await first;

    expect(calls.patches.filter((patch) => patch.access !== undefined)).toEqual([{ access: 'ok' }]);
  });
});

describe('周期与卸载', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('every 的 tick 仅在 show 后运行，hide 暂停、show 重启', () => {
    const loads = createGuardedLoads(() => undefined);
    const tick = vi.fn();

    loads.every(30_000, tick);
    vi.advanceTimersByTime(60_000);
    expect(tick).not.toHaveBeenCalled();

    loads.show();
    vi.advanceTimersByTime(30_000);
    expect(tick).toHaveBeenCalledTimes(1);

    loads.hide();
    vi.advanceTimersByTime(60_000);
    expect(tick).toHaveBeenCalledTimes(1);

    loads.show();
    vi.advanceTimersByTime(30_000);
    expect(tick).toHaveBeenCalledTimes(2);
  });

  it('连续 show 只保留一个定时器（重启而非叠加）', () => {
    const loads = createGuardedLoads(() => undefined);
    const tick = vi.fn();
    loads.every(30_000, tick);

    loads.show();
    loads.show();
    vi.advanceTimersByTime(30_000);

    expect(tick).toHaveBeenCalledTimes(1);
  });

  it('dispose 停止 tick、释放登记资源并丢弃在途', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const tick = vi.fn();
    const feed = { dispose: vi.fn() };
    const pending = deferred<number>();

    loads.every(30_000, tick);
    loads.manage(feed);
    loads.show();
    const running = loads.run(
      spec({ key: 'roster', fetch: () => pending.promise, map: () => ({ roster: 1 }) }),
    );

    loads.dispose();
    vi.advanceTimersByTime(60_000);
    pending.resolve(1);
    await running;

    expect(tick).not.toHaveBeenCalled();
    expect(feed.dispose).toHaveBeenCalledTimes(1);
    expect(calls.patches).toEqual([{ rosterLoading: true, rosterError: '' }]);
  });

  it('dispose 后 run/boot/show 均为 no-op，manage 即时释放', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    sessionReady.mockReset();
    loads.dispose();
    const feed = { dispose: vi.fn() };

    loads.manage(feed);
    loads.every(30_000, () => undefined);
    loads.show();
    await loads.run(spec({ key: 'roster', fetch: async () => 1, map: () => ({ roster: 1 }) }));
    await loads.boot({ resolve: () => ({ access: 'ok' }) });

    expect(feed.dispose).toHaveBeenCalledTimes(1);
    expect(calls.patches).toEqual([]);
    expect(sessionReady).not.toHaveBeenCalled();
  });
});

describe('ready 前置门禁与 invalidate 单键', () => {
  it('ready 完成后仍最新才发请求；被取代则不发请求', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const gate = deferred<void>();
    let fetched = 0;

    const first = loads.run(
      spec({
        key: 'detail',
        ready: () => gate.promise,
        fetch: () => {
          fetched += 1;
          return Promise.resolve('never');
        },
        map: () => ({}),
      }),
    );
    // 门禁未落：另起一轮取代它。
    const second = loads.run(
      spec({ key: 'detail', fetch: async () => 'fresh', map: (v) => ({ detail: v }) }),
    );
    gate.resolve();
    await first;
    await second;

    expect(fetched).toBe(0);
    expect(calls.patches).toContainEqual({ detail: 'fresh' });
  });

  it('ready 只挡本 key；其它 key 不受影响', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);

    await loads.run(
      spec({
        key: 'roster',
        ready: async () => undefined,
        fetch: async () => 1,
        map: (v) => ({ roster: v }),
      }),
    );
    expect(calls.patches).toContainEqual({ roster: 1 });
  });

  it('invalidate 只作废单键在途，其它键仍可写入', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const roster = deferred<number>();
    const events = deferred<number>();

    const rosterRun = loads.run(
      spec({ key: 'roster', fetch: () => roster.promise, map: (v) => ({ roster: v }) }),
    );
    const eventsRun = loads.run(
      spec({ key: 'events', fetch: () => events.promise, map: (v) => ({ events: v }) }),
    );

    loads.invalidate('roster');
    roster.resolve(1);
    events.resolve(2);
    await rosterRun;
    await eventsRun;

    expect(calls.patches).not.toContainEqual({ roster: 1 });
    expect(calls.patches).toContainEqual({ events: 2 });
  });

  it('refreshGuard 静默刷新时保留原 loading/error 与 keep 字段', () => {
    const guard = refreshGuard({
      silent: true,
      loaded: true,
      state: { loading: false, error: '旧错误' },
      keep: () => ({ summary: '旧摘要' }),
      reset: { summary: '' },
      notify: () => undefined,
    });

    expect(guard.begin?.()).toEqual({ loading: false, error: '旧错误', summary: '旧摘要' });
  });

  it('refreshGuard 未加载或首次失败后按普通加载开始，不保留旧错误', () => {
    const guard = refreshGuard({
      silent: true,
      loaded: false,
      state: { loading: false, error: '旧错误' },
      reset: { summary: '' },
      fallback: { rows: [] },
      notify: () => undefined,
    });

    expect(guard.begin?.()).toEqual({ summary: '' });
    expect(guard.fallback).toEqual({ rows: [] });
  });

  it('refreshGuard 静默刷新失败保留旧内容并提示，不应用空态回退', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const notify = vi.fn();
    const onReset = vi.fn();

    await loads.run(
      spec({
        fetch: async () => Promise.reject(new Error('网络抖动')),
        map: () => ({ roster: 1 }),
        ...refreshGuard({
          silent: true,
          loaded: true,
          state: { loading: false, error: '' },
          notify,
          onReset,
          fallback: { roster: [] },
        }),
      }),
    );

    expect(notify).toHaveBeenCalledWith('网络抖动');
    expect(onReset).not.toHaveBeenCalled();
    expect(calls.patches).toEqual([
      { rosterLoading: true, rosterError: '', loading: false, error: '' },
      {},
      { rosterLoading: false },
    ]);
  });

  it('refreshGuard 非保留失败时复位页面状态并写入 error 与 fallback', async () => {
    const calls = recorder();
    const loads = createGuardedLoads(calls.setData);
    const onReset = vi.fn();

    await loads.run(
      spec({
        fetch: async () => Promise.reject(new Error('首次失败')),
        map: () => ({ roster: 1 }),
        ...refreshGuard({
          silent: false,
          loaded: false,
          state: { loading: false, error: '' },
          notify: () => undefined,
          onReset,
          fallback: { roster: [] },
        }),
      }),
    );

    expect(onReset).toHaveBeenCalledTimes(1);
    expect(calls.patches).toEqual([
      { rosterLoading: true, rosterError: '' },
      { roster: [], rosterError: '首次失败' },
      { rosterLoading: false },
    ]);
  });
});
