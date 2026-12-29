import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { PlayerPublic } from '../miniprogram/types/api';

const mocks = vi.hoisted(() => ({
  fetchTeamStats: vi.fn(),
  listTeamPlayers: vi.fn(),
  listMatchSeasons: vi.fn(),
  showToast: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  fetchTeamStats: mocks.fetchTeamStats,
  listTeamPlayers: mocks.listTeamPlayers,
  listMatchSeasons: mocks.listMatchSeasons,
}));

interface TeamPage {
  data: {
    seasons: string[];
    seasonIndex: number;
    groups: Array<{ position: number; label: string; players: Array<{ id: number }> }>;
    loading: boolean;
    error: string;
  };
  hasLoaded: boolean;
  loadRegistry: unknown;
  loadPlayers(silent?: boolean): Promise<void>;
  setData(patch: Record<string, unknown>): void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

function player(id: number): PlayerPublic {
  return {
    id,
    name: `球员${id}`,
    jersey: id,
    position: 3,
    positionLabel: '前锋',
    region: null,
    remark: null,
    avatarUrl: null,
    skill: 3,
    type: 1,
    appearances: 0,
    matchCount: 0,
  };
}

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/team/index');
});

beforeEach(() => {
  for (const mock of Object.values(mocks)) {
    mock.mockReset();
  }
  mocks.fetchTeamStats.mockResolvedValue({ season: '2026', items: [] });
  mocks.listTeamPlayers.mockResolvedValue([]);
  mocks.listMatchSeasons.mockResolvedValue([]);
  vi.stubGlobal('wx', { showToast: mocks.showToast });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function pageInstance(): TeamPage {
  const page = Object.create(pageConfig) as TeamPage;
  page.data = { ...(pageConfig.data as TeamPage['data']) };
  page.hasLoaded = false;
  page.loadRegistry = null;
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

describe('MP05 球队页静默刷新', () => {
  it('静默刷新期间保留旧名单，不回到加载态', async () => {
    mocks.listTeamPlayers.mockResolvedValueOnce([player(1)]);
    const page = pageInstance();
    await page.loadPlayers(true);
    expect(page.data.groups[0]?.players.map((item) => item.id)).toEqual([1]);

    let resolveNext!: (value: PlayerPublic[]) => void;
    mocks.listTeamPlayers.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveNext = resolve;
      }),
    );
    const pending = page.loadPlayers(true);
    expect(page.data.loading).toBe(false);
    expect(page.data.groups[0]?.players.map((item) => item.id)).toEqual([1]);

    resolveNext([player(2)]);
    await pending;
    expect(page.data.loading).toBe(false);
    expect(page.data.groups[0]?.players.map((item) => item.id)).toEqual([2]);
  });

  it('静默刷新失败保留旧名单并 toast，首次加载失败仍进入错误态', async () => {
    mocks.listTeamPlayers.mockResolvedValueOnce([player(1)]);
    const page = pageInstance();
    await page.loadPlayers(true);

    mocks.listTeamPlayers.mockRejectedValueOnce(new Error('网络抖动'));
    await page.loadPlayers(true);
    expect(page.data.error).toBe('');
    expect(page.data.groups[0]?.players.map((item) => item.id)).toEqual([1]);
    expect(mocks.showToast).toHaveBeenCalledWith({ title: '网络抖动', icon: 'none' });

    const fresh = pageInstance();
    mocks.listTeamPlayers.mockRejectedValueOnce(new Error('首次失败'));
    await fresh.loadPlayers(false);
    expect(fresh.data.loading).toBe(false);
    expect(fresh.data.error).toBe('首次失败');
    expect(fresh.data.groups).toEqual([]);
  });
});
