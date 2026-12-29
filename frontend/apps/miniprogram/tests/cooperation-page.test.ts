import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { CooperationView } from '../miniprogram/types/api';

const mocks = vi.hoisted(() => ({
  fetchCooperation: vi.fn(),
  showToast: vi.fn(),
  renderEcChart: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', async (importOriginal) => ({
  ...(await importOriginal<Record<string, unknown>>()),
  fetchCooperation: mocks.fetchCooperation,
}));

vi.mock('../miniprogram/packageDashboard/utils/ec-canvas', () => ({
  renderEcChart: mocks.renderEcChart,
}));

interface CooperationPage {
  data: {
    loading: boolean;
    error: string;
    board: { totalAssists: number } | null;
    ec: { lazyLoad: boolean };
    cellTip: string;
  };
  hasLoaded: boolean;
  chartOption: Record<string, unknown> | null;
  chartTier: boolean | null;
  chartSignature: string;
  chartRetryTimer: ReturnType<typeof setTimeout> | null;
  cellTipTimer: ReturnType<typeof setTimeout> | null;
  loadRegistry: unknown;
  load(silent?: boolean): Promise<void>;
  initChart(retry?: number): void;
  selectComponent(selector: string): unknown;
  onUnload(): void;
  setData(patch: Record<string, unknown>, callback?: () => void): void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

function view(overrides: Partial<CooperationView> = {}): CooperationView {
  return {
    players: [
      { playerId: 1, name: '高拉特', jersey: 11, assists: 2, assistedGoals: 1 },
      { playerId: 2, name: '塔利斯卡', jersey: 24, assists: 1, assistedGoals: 2 },
    ],
    cells: [
      { fromPlayerId: 1, toPlayerId: 2, count: 2 },
      { fromPlayerId: 2, toPlayerId: 1, count: 1 },
    ],
    topPairs: [
      { firstPlayerId: 1, secondPlayerId: 2, total: 3, firstToSecond: 2, secondToFirst: 1 },
    ],
    totalAssists: 4,
    guestInvolvedAssists: 0,
    ...overrides,
  };
}

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/packageDashboard/pages/cooperation/index');
});

beforeEach(() => {
  mocks.fetchCooperation.mockReset();
  mocks.showToast.mockReset();
  mocks.renderEcChart.mockReset();
  mocks.fetchCooperation.mockResolvedValue(view());
  vi.stubGlobal('wx', { showToast: mocks.showToast });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function pageInstance() {
  const component: { chart?: Record<string, unknown> } = {};
  const page = Object.create(pageConfig) as CooperationPage;
  page.data = { ...(pageConfig.data as CooperationPage['data']) };
  page.hasLoaded = false;
  page.chartOption = null;
  page.chartTier = null;
  page.chartSignature = '';
  page.chartRetryTimer = null;
  page.cellTipTimer = null;
  page.loadRegistry = null;
  page.selectComponent = () => component;
  page.setData = (patch, callback) => {
    Object.assign(page.data, patch);
    callback?.();
  };
  return { page, component };
}

describe('MP22 相互配合页静默刷新', () => {
  it('首次加载绘制图表；静默刷新数据未变且图表存活时不重绘', async () => {
    const { page, component } = pageInstance();
    await page.load(false);
    expect(page.data.board?.totalAssists).toBe(4);
    expect(mocks.renderEcChart).toHaveBeenCalledTimes(1);

    // 模拟 ec-canvas 重建后实例存在（真实 init 回调异步挂载 chart）
    component.chart = { setOption: vi.fn(), dispose: vi.fn() };
    await page.load(true);
    expect(page.data.loading).toBe(false);
    expect(page.data.board?.totalAssists).toBe(4);
    expect(mocks.renderEcChart).toHaveBeenCalledTimes(1);

    mocks.fetchCooperation.mockResolvedValueOnce(
      view({
        topPairs: [
          { firstPlayerId: 1, secondPlayerId: 2, total: 4, firstToSecond: 3, secondToFirst: 1 },
        ],
      }),
    );
    await page.load(true);
    expect(mocks.renderEcChart).toHaveBeenCalledTimes(2);
  });

  it('图表实例未就绪时重复刷新仍会重新绘制', async () => {
    const { page } = pageInstance();
    await page.load(false);
    expect(mocks.renderEcChart).toHaveBeenCalledTimes(1);

    await page.load(true);
    expect(mocks.renderEcChart).toHaveBeenCalledTimes(2);
  });

  it('静默刷新失败保留旧矩阵并 toast，首次加载失败进入错误态', async () => {
    const { page } = pageInstance();
    await page.load(false);

    mocks.fetchCooperation.mockRejectedValueOnce(new Error('网络抖动'));
    await page.load(true);
    expect(page.data.error).toBe('');
    expect(page.data.board?.totalAssists).toBe(4);
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '网络抖动', icon: 'none' });

    const fresh = pageInstance();
    mocks.fetchCooperation.mockRejectedValueOnce(new Error('首次失败'));
    await fresh.page.load(false);
    expect(fresh.page.data.loading).toBe(false);
    expect(fresh.page.data.error).toBe('首次失败');
    expect(fresh.page.data.board).toBeNull();
  });

  it('首次加载失败后再次进入显示加载态并清除旧错误', async () => {
    const { page } = pageInstance();
    mocks.fetchCooperation.mockRejectedValueOnce(new Error('首次失败'));
    await page.load(false);
    expect(page.data.error).toBe('首次失败');

    let resolveNext!: (value: CooperationView) => void;
    mocks.fetchCooperation.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveNext = resolve;
      }),
    );
    const pending = page.load(page.hasLoaded);
    expect(page.data.loading).toBe(true);
    expect(page.data.error).toBe('');

    resolveNext(view());
    await pending;
    expect(page.data.loading).toBe(false);
    expect(page.data.error).toBe('');
    expect(page.data.board?.totalAssists).toBe(4);
  });
});
