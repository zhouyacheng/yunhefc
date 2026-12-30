import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { LineupView } from '../miniprogram/types/api';
import { currentSeason } from '../miniprogram/utils/season';

const writes = vi.hoisted(() => ({
  signup: vi.fn(),
  cancel: vi.fn(),
  confirmCancel: vi.fn(),
}));

const lineupApi = vi.hoisted(() => ({ fetchLineup: vi.fn() }));

vi.mock('../miniprogram/utils/api-client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../miniprogram/utils/api-client')>();
  return { ...actual, fetchLineup: lineupApi.fetchLineup };
});

vi.mock('../miniprogram/utils/registration-writes', async (importOriginal) => {
  const actual =
    await importOriginal<typeof import('../miniprogram/utils/registration-writes')>();
  return {
    ...actual,
    signup: writes.signup,
    cancel: writes.cancel,
    confirmCancel: writes.confirmCancel,
  };
});

const captured = vi.hoisted(() => ({
  page: null as unknown,
  navigateTo: vi.fn(),
  switchTab: vi.fn(),
  showToast: vi.fn(),
}));

interface PageInstanceData {
  id?: number;
  seq?: number;
  detail: { id?: number; season: string; type?: number; ourSide?: number } | null;
  roster: { guest: { playerId: number }[] };
  guestsResolved: boolean;
  signupBusy?: boolean;
  actionError?: string;
  actionMessage?: string;
  signup?: { visible: boolean; action: string; disabled: boolean } | null;
  canViewLineup?: boolean;
  lineupSide?: number;
  lineupRaw?: LineupView | null;
  lineup?: { formationName: string; slots: unknown[]; bench: unknown[] } | null;
  lineupLoading?: boolean;
  lineupError?: string;
  eventsLoading?: boolean;
  eventsError?: string;
  rawEvents?: unknown[];
}

interface PageInstance {
  data: PageInstanceData;
  lineupSides: Record<
    number,
    { view: LineupView | null; loading: boolean; error: string; sideSeq: number }
  >;
  onPlayerTap: (event: { currentTarget: { dataset: { id?: number | string | null } } }) => void;
  goHome: () => void;
  goGroupingRules: () => void;
  switchLineupSide: (event: { currentTarget: { dataset: { side?: number | string } } }) => void;
  loadLineup: (side: number, options?: { silent?: boolean }) => Promise<void>;
  signupNow: () => Promise<void>;
  load: (silent: boolean) => Promise<void>;
  setData: (patch: Partial<PageInstanceData>) => void;
}

beforeAll(async () => {
  (globalThis as unknown as { Page: (config: unknown) => void }).Page = (config) => {
    captured.page = config;
  };
  await import('../miniprogram/pages/match-detail/index');
});

function pageInstance(
  detail: PageInstanceData['detail'] = { season: '2025' },
  guestIds: number[] = [],
  guestsResolved = true,
  extraData: Partial<PageInstanceData> = {},
): PageInstance {
  const instance = Object.create(captured.page as Record<string, unknown>) as PageInstance;
  instance.data = {
    detail,
    roster: { guest: guestIds.map((playerId) => ({ playerId })) },
    guestsResolved,
    ...extraData,
  };
  instance.setData = (patch) => Object.assign(instance.data, patch);
  return instance;
}

beforeEach(() => {
  captured.navigateTo.mockReset();
  captured.switchTab.mockReset();
  captured.showToast.mockReset();
  writes.signup.mockReset();
  writes.cancel.mockReset();
  writes.confirmCancel.mockReset();
  lineupApi.fetchLineup.mockReset();
  vi.stubGlobal('wx', {
    navigateTo: captured.navigateTo,
    switchTab: captured.switchTab,
    showToast: captured.showToast,
  });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('MP04 比赛详情：回到首页快捷入口', () => {
  it('点击后切换回首页 tab', () => {
    pageInstance().goHome();
    expect(captured.switchTab).toHaveBeenCalledWith({ url: '/pages/home/index' });
  });
});

describe('MP04 比赛详情：分组规则入口', () => {
  it('点击后进入 MP23 分组规则页', () => {
    pageInstance().goGroupingRules();
    expect(captured.navigateTo).toHaveBeenCalledWith({ url: '/pages/grouping-rules/index' });
  });
});

describe('MP04 比赛详情：球员点击跳转 MP20', () => {
  it('携带本场赛季跳转球员个人比赛数据页', () => {
    pageInstance().onPlayerTap({ currentTarget: { dataset: { id: 1002 } } });
    expect(captured.navigateTo).toHaveBeenCalledWith({
      url: '/pages/team-player/index?playerId=1002&season=2025',
    });
  });

  it('本场赛季缺失或非法时回退当前赛季', () => {
    pageInstance({ season: '' }).onPlayerTap({ currentTarget: { dataset: { id: 1002 } } });
    pageInstance({ season: 'abcd' }).onPlayerTap({ currentTarget: { dataset: { id: 1002 } } });
    expect(captured.navigateTo).toHaveBeenCalledWith({
      url: `/pages/team-player/index?playerId=1002&season=${currentSeason()}`,
    });
  });

  it('非法球员 id 不跳转', () => {
    pageInstance().onPlayerTap({ currentTarget: { dataset: { id: null } } });
    pageInstance().onPlayerTap({ currentTarget: { dataset: { id: 'abc' } } });
    expect(captured.navigateTo).not.toHaveBeenCalled();
  });

  it('外挂球员不跳转', () => {
    pageInstance({ season: '2025' }, [1016]).onPlayerTap({
      currentTarget: { dataset: { id: 1016 } },
    });
    expect(captured.navigateTo).not.toHaveBeenCalled();
  });

  it('外挂名单未解析时不跳转', () => {
    pageInstance({ season: '2025' }, [], false).onPlayerTap({
      currentTarget: { dataset: { id: 1002 } },
    });
    expect(captured.navigateTo).not.toHaveBeenCalled();
  });
});

describe('MP04 比赛详情：报名成功提示', () => {
  it('报名成功后不弹轻提示，仅静默刷新详情', async () => {
    writes.signup.mockImplementation(async (_id: number, options?: { silent?: boolean }) => ({
      ok: true,
      patch: {},
      toast: options?.silent ? '' : '报名成功',
    }));
    const instance = pageInstance({ id: 7, season: '2025' }, [], true, {
      signupBusy: false,
      actionError: '',
      actionMessage: '',
      signup: { visible: true, action: 'signup', disabled: false },
    });
    instance.load = vi.fn().mockResolvedValue(undefined);

    await instance.signupNow();

    expect(writes.signup).toHaveBeenCalledWith(7, { silent: true });
    expect(instance.load).toHaveBeenCalledWith(true);
    expect(captured.showToast).not.toHaveBeenCalled();
    expect(instance.data.actionMessage).toBe('');
    expect(instance.data.signupBusy).toBe(false);
  });
});

describe('MP04 比赛详情：阵容侧别缓存与切换', () => {
  const lineupOf = (side: 0 | 1): LineupView => ({
    side,
    formation: {
      id: 1,
      name: side === 0 ? '主队阵型' : '客队阵型',
      isPreset: true,
      slots: [{ slotKey: 'GK', role: 0, roleLabel: 'GOALKEEPER', x: 50, y: 90 }],
    },
    starters: [
      {
        slotKey: 'GK',
        player: { id: side === 0 ? 1001 : 2001, name: `测试${side}`, jersey: 1, position: 0 },
      },
    ],
    bench: [],
  });

  const sideState = (view: LineupView | null = null) => ({
    view,
    loading: false,
    error: '',
    sideSeq: 0,
  });

  function lineupInstance(extraData: Partial<PageInstanceData> = {}): PageInstance {
    const instance = pageInstance({ id: 7, season: '2026', type: 0, ourSide: 0 }, [], true, {
      seq: 1,
      canViewLineup: true,
      lineupSide: 0,
      lineupRaw: null,
      lineup: null,
      lineupLoading: false,
      lineupError: '',
      eventsLoading: false,
      eventsError: '',
      rawEvents: [],
      ...extraData,
    });
    instance.lineupSides = {};
    return instance;
  }

  it('切到已缓存侧别直接展示，不重新请求也不进入加载态', () => {
    const instance = lineupInstance({ lineupSide: 0, lineupRaw: lineupOf(0) });
    instance.lineupSides = {
      0: sideState(lineupOf(0)),
      1: sideState(lineupOf(1)),
    };

    instance.switchLineupSide({ currentTarget: { dataset: { side: 1 } } });

    expect(lineupApi.fetchLineup).not.toHaveBeenCalled();
    expect(instance.data.lineupSide).toBe(1);
    expect(instance.data.lineupLoading).toBe(false);
    expect(instance.data.lineup?.formationName).toBe('客队阵型');
  });

  it('在途切换回原侧别后再切回不重复发起请求，且迟到结果仍落到当前侧别', async () => {
    let resolve!: (view: LineupView) => void;
    lineupApi.fetchLineup.mockReturnValue(
      new Promise<LineupView>((res) => {
        resolve = res;
      }),
    );
    const instance = lineupInstance({ lineupSide: 0, lineupRaw: lineupOf(0) });
    instance.lineupSides = { 0: sideState(lineupOf(0)) };

    instance.switchLineupSide({ currentTarget: { dataset: { side: 1 } } });
    expect(instance.data.lineupLoading).toBe(true);
    instance.switchLineupSide({ currentTarget: { dataset: { side: 0 } } });
    expect(instance.data.lineupLoading).toBe(false);
    expect(instance.data.lineup?.formationName).toBe('主队阵型');
    instance.switchLineupSide({ currentTarget: { dataset: { side: 1 } } });
    expect(lineupApi.fetchLineup).toHaveBeenCalledTimes(1);

    resolve(lineupOf(1));
    await vi.waitFor(() => {
      expect(instance.data.lineupLoading).toBe(false);
    });
    expect(instance.data.lineupSide).toBe(1);
    expect(instance.data.lineup?.formationName).toBe('客队阵型');
  });

  it('静默刷新失败保留已展示阵容并轻提示', async () => {
    lineupApi.fetchLineup.mockRejectedValue(new Error('网络异常'));
    const instance = lineupInstance({
      lineupSide: 0,
      lineupRaw: lineupOf(0),
      lineup: { formationName: '主队阵型', slots: [], bench: [] },
    });
    instance.lineupSides = { 0: sideState(lineupOf(0)) };

    await instance.loadLineup(0, { silent: true });

    expect(captured.showToast).toHaveBeenCalledWith({ title: '网络异常', icon: 'none' });
    expect(instance.data.lineup?.formationName).toBe('主队阵型');
    expect(instance.data.lineupError).toBe('');
  });
});

describe('MP04 比赛详情：阵容标识事件来源', () => {
  it('事件加载中或失败时返回空数组，加载完成后返回 rawEvents', () => {
    const rawEvents = [{ id: 1 }];
    const make = (data: Record<string, unknown>) => {
      const instance = Object.create(captured.page as Record<string, unknown>) as {
        data: Record<string, unknown>;
        lineupEvents: () => unknown[];
      };
      instance.data = data;
      return instance;
    };

    expect(make({ eventsLoading: true, eventsError: '', rawEvents }).lineupEvents()).toEqual([]);
    expect(make({ eventsLoading: false, eventsError: '失败', rawEvents }).lineupEvents()).toEqual(
      [],
    );
    expect(make({ eventsLoading: false, eventsError: '', rawEvents }).lineupEvents()).toEqual(
      rawEvents,
    );
  });
});
