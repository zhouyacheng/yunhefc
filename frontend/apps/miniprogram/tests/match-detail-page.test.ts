import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { currentSeason } from '../miniprogram/utils/season';

const writes = vi.hoisted(() => ({
  signup: vi.fn(),
  cancel: vi.fn(),
  confirmCancel: vi.fn(),
}));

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
  detail: { id?: number; season: string } | null;
  roster: { guest: { playerId: number }[] };
  guestsResolved: boolean;
  signupBusy?: boolean;
  actionError?: string;
  actionMessage?: string;
  signup?: { visible: boolean; action: string; disabled: boolean } | null;
}

interface PageInstance {
  data: PageInstanceData;
  onPlayerTap: (event: { currentTarget: { dataset: { id?: number | string | null } } }) => void;
  goHome: () => void;
  goGroupingRules: () => void;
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
  detail: { id?: number; season: string } | null = { season: '2025' },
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
