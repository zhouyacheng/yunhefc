// 受代次守卫的加载与页面生命周期脚手架：迟到响应丢弃、loading/error/finally、boot 门禁、
// 30 秒周期、feed 释放收进一处。页面只提供 fetcher、成功映射与空态回退；
// onShow/onHide/onUnload 走 refresh/show/hide/dispose，不再逐页手写 requestSeq、stopTimer 与 dispose 顺序。
import { errorMessage } from './api-errors';
import { sessionReady } from './session';

export interface GuardedLoadSpec<T> {
  /** loader 标识：loading/error 分别写入 `${key}Loading`、`${key}Error`；空 key 为页面级唯一加载，写 `loading`、`error`。 */
  key: string;
  /** 请求。 */
  fetch: () => Promise<T>;
  /** 成功映射：返回要写入 data 的字段；仅在响应仍为最新时调用。 */
  map: (value: T) => Record<string, unknown>;
  /** 失败时额外写入的字段（空态回退）；可为函数以顺带清理缓存变量；fail 返回补丁时不生效。 */
  fallback?: Record<string, unknown> | (() => Record<string, unknown>);
  /** 请求前与 loading/error 一起写入的字段（后写，可覆盖自动 loading 以保持静默刷新）；可为函数。 */
  begin?: Record<string, unknown> | (() => Record<string, unknown>);
  /** 默认错误文案。 */
  errorText: string;
  /** 成功写入后、仍为最新时执行（如重算窗口状态、触发次级加载）。 */
  after?: () => void;
  /** 成功写入且 loading=false 的 setData 渲染完成后执行（仅当前代次；如初始化画布组件）。 */
  afterRender?: () => void;
  /** 发请求前等待的前置门禁（如 sessionReady）；门禁后若已被取代则中止，不发多余请求。 */
  ready?: () => Promise<unknown>;
  /** 定制失败写入（404 空态、静默刷新保旧内容并 toast）；返回补丁则原样写入，返回 null 走默认 fallback+error。 */
  fail?: (error: unknown, message: string) => Record<string, unknown> | null;
  /** 成功渲染后的延迟合并（如统计后到）：不阻塞 loading 复位，结果仍受代次守卫。 */
  then?: (value: T) => Promise<Record<string, unknown> | null>;
}

export interface BootSpec {
  /** 非静默时在 sessionReady 之前写入的字段（如 { access: 'loading' }）。 */
  pending?: Record<string, unknown>;
  /** sessionReady 之后计算并写入（access 与派生权限字段）；写入即视为首帧就绪（booted）。 */
  resolve: () => Record<string, unknown>;
  /** resolve 写入后继续加载主内容；boot/refresh 会等待其完成。 */
  after?: (patch: Record<string, unknown>) => Promise<void> | void;
}

export interface Disposable {
  dispose(): void;
}

export interface GuardedLoads {
  /** 运行一次；同一 key 的旧运行随后返回的响应被丢弃。 */
  run<T>(spec: GuardedLoadSpec<T>): Promise<void>;
  /** 记录 boot 门禁 spec 并非静默执行一次（onLoad）；sessionReady 等待受代次守卫。 */
  boot(spec: BootSpec): Promise<void>;
  /** 首帧就绪后静默重跑 boot（onShow、下拉刷新）；尚未就绪时 no-op。 */
  refresh(): Promise<void>;
  /** 注册周期 tick：show 时启动、hide 时暂停、dispose 永久停止。 */
  every(ms: number, tick: () => void): void;
  /** 页面 onShow：重启已注册的周期 tick。 */
  show(): void;
  /** 页面 onHide：停止周期 tick。 */
  hide(): void;
  /** 注册与页面同生命周期的资源（分页 feed 等）；dispose 时统一释放。 */
  manage(disposable: Disposable): void;
  /** 仅使在途运行过期，不触发请求，也不动周期与登记资源。 */
  invalidateAll(): void;
  /** 使单个 key 的在途运行过期（主加载重载时保留封面等无关 loader 的在途结果）。 */
  invalidate(key: string): void;
  /** 页面 onUnload：使在途运行过期、停止周期 tick 并 dispose 登记资源。 */
  dispose(): void;
}

/** boot 门禁的 loader 标识；与业务 loader 共用代次登记表。 */
const BOOT_KEY = '@boot';

/** 静默刷新时保留已有 loading/error 展示，不把页面打回加载骨架；成功 map 需写 `error: ''` 清除错误。 */
function silentRefreshBegin(
  silent: boolean,
  state: { loading: boolean; error: string },
  keep?: Record<string, unknown>,
): Record<string, unknown> {
  return silent ? { loading: state.loading, error: state.error, ...keep } : {};
}

export interface RefreshGuardOptions {
  /** 是否本次为静默刷新（如 onShow 返回）；仅当已成功加载过内容时生效。 */
  silent: boolean;
  /** 是否已成功加载过内容；首次加载与失败后的再次进入按普通加载展示 loading 与错误态。 */
  loaded: boolean;
  /** 当前页面 data 中的 loading/error 与静默刷新时要保留的字段。 */
  state: { loading: boolean; error: string };
  /** 静默刷新开始时额外保留的字段（如榜单摘要）。 */
  keep?: () => Record<string, unknown>;
  /** 非静默刷新开始时额外写入/清理的字段（如清空摘要）。 */
  reset?: Record<string, unknown> | (() => Record<string, unknown>);
  /** 非保留失败时复位页面内部状态（如清空已加载列表与标记）。 */
  onReset?: () => void;
  /** 非保留失败时的空态回退字段。 */
  fallback?: Record<string, unknown> | (() => Record<string, unknown>);
  /** 静默刷新失败提示（如 toast）。 */
  notify: (message: string) => void;
}

/**
 * 页面主加载的静默刷新守卫：已加载内容时保留旧内容与 loading/error，失败仅提示不回退空态；
 * 首次加载/失败后再进入按普通加载展示 loading 与错误态。返回 begin/fail/fallback 三段。
 */
export function refreshGuard(options: RefreshGuardOptions): {
  begin: () => Record<string, unknown>;
  fail: (error: unknown, message: string) => Record<string, unknown> | null;
  fallback: Record<string, unknown> | (() => Record<string, unknown>);
} {
  const preserving = options.silent && options.loaded;
  return {
    begin: () => ({
      ...silentRefreshBegin(preserving, options.state, options.keep?.()),
      ...(preserving ? {} : patchOf(options.reset)),
    }),
    fail: (_error, message) => {
      if (preserving) {
        options.notify(message);
        return {};
      }
      options.onReset?.();
      return null;
    },
    fallback: options.fallback ?? {},
  };
}

function patchOf(
  value: Record<string, unknown> | (() => Record<string, unknown>) | undefined,
): Record<string, unknown> {
  return typeof value === 'function' ? value() : (value ?? {});
}

/** 按页面共享代次；每个 key 独立计数，互不影响。 */
export function createGuardedLoads(
  setData: (patch: Record<string, unknown>, callback?: () => void) => void,
): GuardedLoads {
  const generations = new Map<string, number>();
  const ticks: Array<{
    ms: number;
    fn: () => void;
    handle: ReturnType<typeof setInterval> | null;
  }> = [];
  const owned: Disposable[] = [];
  let bootSpec: BootSpec | null = null;
  let hasBooted = false;
  let visible = false;
  let disposed = false;

  function isCurrent(key: string, generation: number): boolean {
    return generations.get(key) === generation;
  }

  async function run<T>(spec: GuardedLoadSpec<T>): Promise<void> {
    if (disposed) {
      return;
    }
    const { key } = spec;
    const generation = (generations.get(key) ?? 0) + 1;
    const loadingField = key ? `${key}Loading` : 'loading';
    const errorField = key ? `${key}Error` : 'error';
    generations.set(key, generation);
    setData({ [loadingField]: true, [errorField]: '', ...patchOf(spec.begin) });
    let rendered: (() => void) | undefined;
    try {
      if (spec.ready) {
        await spec.ready();
        if (!isCurrent(key, generation)) {
          return;
        }
      }
      const value = await spec.fetch();
      if (!isCurrent(key, generation)) {
        return;
      }
      setData(spec.map(value));
      rendered = spec.afterRender;
      spec.after?.();
      if (spec.then) {
        void Promise.resolve(spec.then(value))
          .then((patch) => {
            if (patch && isCurrent(key, generation)) {
              setData(patch);
            }
          })
          .catch(() => undefined);
      }
    } catch (error) {
      if (!isCurrent(key, generation)) {
        return;
      }
      const message = errorMessage(error, spec.errorText);
      const custom = spec.fail ? spec.fail(error, message) : null;
      setData(custom ?? { ...patchOf(spec.fallback), [errorField]: message });
    } finally {
      if (isCurrent(key, generation)) {
        setData({ [loadingField]: false }, rendered);
      }
    }
  }

  async function runBoot(silent: boolean): Promise<void> {
    if (disposed || !bootSpec) {
      return;
    }
    const spec = bootSpec;
    const generation = (generations.get(BOOT_KEY) ?? 0) + 1;
    generations.set(BOOT_KEY, generation);
    if (!silent && spec.pending) {
      setData(spec.pending);
    }
    await sessionReady();
    if (!isCurrent(BOOT_KEY, generation)) {
      return;
    }
    const patch = spec.resolve();
    setData(patch);
    hasBooted = true;
    await spec.after?.(patch);
  }

  async function boot(spec: BootSpec): Promise<void> {
    bootSpec = spec;
    await runBoot(false);
  }

  async function refresh(): Promise<void> {
    if (hasBooted) {
      await runBoot(true);
    }
  }

  function stopAllTicks(): void {
    for (const tick of ticks) {
      if (tick.handle !== null) {
        clearInterval(tick.handle);
        tick.handle = null;
      }
    }
  }

  function every(ms: number, tick: () => void): void {
    if (disposed) {
      return;
    }
    ticks.push({ ms, fn: tick, handle: null });
    if (visible) {
      restartTicks();
    }
  }

  function restartTicks(): void {
    stopAllTicks();
    for (const tick of ticks) {
      tick.handle = setInterval(() => tick.fn(), tick.ms);
    }
  }

  function show(): void {
    if (disposed) {
      return;
    }
    visible = true;
    restartTicks();
  }

  function hide(): void {
    visible = false;
    stopAllTicks();
  }

  function manage(disposable: Disposable): void {
    if (disposed) {
      disposable.dispose();
      return;
    }
    owned.push(disposable);
  }

  function invalidateAll(): void {
    for (const [key, generation] of generations) {
      generations.set(key, generation + 1);
    }
  }

  function invalidate(key: string): void {
    generations.set(key, (generations.get(key) ?? 0) + 1);
  }

  function dispose(): void {
    if (disposed) {
      return;
    }
    disposed = true;
    invalidateAll();
    visible = false;
    stopAllTicks();
    ticks.length = 0;
    for (const disposable of owned.splice(0, owned.length)) {
      disposable.dispose();
    }
  }

  return {
    run,
    boot,
    refresh,
    every,
    show,
    hide,
    manage,
    invalidateAll,
    invalidate,
    dispose,
  };
}
