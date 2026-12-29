import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

const mocks = vi.hoisted(() => ({
  fetchLeaderboards: vi.fn(),
  listMatchSeasons: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => mocks);

const captured = vi.hoisted(() => ({
  page: null as unknown,
  navigateTo: vi.fn(),
}));

interface PageInstance {
  data: {
    boardKey: string;
    windows: Array<{ key: string; label: string }>;
    windowKey: string;
    mainLabel: string;
    summary: string;
    rows: unknown[];
    loading: boolean;
    error: string;
  };
  setData: (patch: Record<string, unknown>) => void;
  onLoad: (query: Record<string, string | undefined>) => void;
  loadWindows: () => Promise<void>;
  loadBoards: (silent?: boolean) => Promise<void>;
  onPlayerTap: (event: { currentTarget: { dataset: { id: number } } }) => void;
}

const baseEntry = {
  playerId: 1,
  name: '球员',
  jersey: 10,
  position: 2,
  avatarUrl: null,
  appearances: 0,
  goals: 0,
  assists: 0,
  ownGoals: 0,
  internalAppearances: 0,
  internalWins: 0,
  winRate: null,
  goalsPerMatch: 0,
  assistsPerMatch: 0,
  career: null,
  history: null,
};

function entry(patch: Partial<typeof baseEntry>) {
  return { ...baseEntry, ...patch };
}

beforeAll(async () => {
  (globalThis as unknown as { Page: (config: unknown) => void }).Page = (config) => {
    captured.page = config;
  };
  await import('../miniprogram/pages/leaderboard/index');
});

function pageInstance(): PageInstance {
  const config = captured.page as Record<string, unknown> & { data: Record<string, unknown> };
  const page = Object.create(config) as PageInstance;
  page.data = { ...config.data } as PageInstance['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date('2026-06-01T00:00:00Z'));
  mocks.fetchLeaderboards.mockReset();
  mocks.listMatchSeasons.mockReset();
  captured.navigateTo.mockReset();
  vi.stubGlobal('wx', { navigateTo: captured.navigateTo });
});

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('MP09 排行榜页', () => {
  it('默认出场榜，赛季窗口只含四位赛季且不含生涯累计', async () => {
    mocks.listMatchSeasons.mockResolvedValue(['2025', 'all', '202', '2026']);
    const page = pageInstance();

    page.onLoad({});
    await page.loadWindows();

    expect(page.data.boardKey).toBe('appearances');
    expect(page.data.windows.map((window) => window.key)).toEqual(['2026', '2025']);
    expect(page.data.windows.some((window) => window.label.includes('生涯'))).toBe(false);
  });

  it('始终按赛季口径请求，并沿用入口赛季', async () => {
    mocks.listMatchSeasons.mockResolvedValue(['2025', '2026']);
    mocks.fetchLeaderboards.mockResolvedValue({
      season: '2025',
      scope: 'season',
      items: [entry({ playerId: 1036, name: '排行甲' })],
    });
    const page = pageInstance();

    page.onLoad({ season: '2025' });
    await page.loadWindows();
    await page.loadBoards();

    expect(mocks.fetchLeaderboards).toHaveBeenCalledWith({ season: '2025', scope: 'season' });
    expect(page.data.mainLabel).toBe('2025 赛季');
    expect(page.data.summary).toBe(
      '1 名正式球员 · 2025 赛季 · 最多延迟 1 分钟 · 点击球员姓名查看个人比赛数据',
    );
  });

  it('空列表不展示摘要，重新加载期间清空旧摘要', async () => {
    mocks.listMatchSeasons.mockResolvedValue(['2025', '2026']);
    mocks.fetchLeaderboards.mockResolvedValueOnce({
      season: '2026',
      scope: 'season',
      items: [entry({ playerId: 1036, name: '排行甲' })],
    });
    const page = pageInstance();

    page.onLoad({});
    await page.loadWindows();
    await page.loadBoards();
    expect(page.data.summary).toContain('点击球员姓名查看个人比赛数据');

    let resolveNext!: (value: unknown) => void;
    mocks.fetchLeaderboards.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveNext = resolve;
      }),
    );
    const pending = page.loadBoards();
    expect(page.data.summary).toBe('');

    resolveNext({ season: '2026', scope: 'season', items: [] });
    await pending;
    expect(page.data.summary).toBe('');
  });

  it('无入口赛季时按当前年份请求', async () => {
    mocks.listMatchSeasons.mockResolvedValue([]);
    mocks.fetchLeaderboards.mockResolvedValue({ season: '2026', scope: 'season', items: [] });
    const page = pageInstance();

    page.onLoad({});
    await page.loadWindows();
    await page.loadBoards();

    expect(mocks.fetchLeaderboards).toHaveBeenCalledWith({ season: '2026', scope: 'season' });
    expect(page.data.mainLabel).toBe('当前赛季');
  });

  it('点击球员进入个人比赛数据页并保留所选赛季', async () => {
    mocks.listMatchSeasons.mockResolvedValue(['2025', '2026']);
    mocks.fetchLeaderboards.mockResolvedValue({ season: '2025', scope: 'season', items: [] });
    const page = pageInstance();

    page.onLoad({ season: '2025' });
    await page.loadWindows();
    page.onPlayerTap({ currentTarget: { dataset: { id: 1036 } } });

    expect(captured.navigateTo).toHaveBeenCalledWith({
      url: '/pages/team-player/index?playerId=1036&season=2025',
    });
  });

  it('静默刷新保留旧榜单与摘要，不闪回加载态', async () => {
    mocks.listMatchSeasons.mockResolvedValue(['2026']);
    mocks.fetchLeaderboards.mockResolvedValueOnce({
      season: '2026',
      scope: 'season',
      items: [entry({ playerId: 1036, name: '排行甲' })],
    });
    const page = pageInstance();

    page.onLoad({});
    await page.loadWindows();
    await page.loadBoards();
    expect(page.data.rows).toHaveLength(1);
    expect(page.data.loading).toBe(false);

    let resolveNext!: (value: unknown) => void;
    mocks.fetchLeaderboards.mockReturnValueOnce(
      new Promise((resolve) => {
        resolveNext = resolve;
      }),
    );
    const pending = page.loadBoards(true);
    expect(page.data.loading).toBe(false);
    expect(page.data.rows).toHaveLength(1);
    expect(page.data.summary).toContain('点击球员姓名查看个人比赛数据');

    resolveNext({ season: '2026', scope: 'season', items: [] });
    await pending;
    expect(page.data.loading).toBe(false);
    expect(page.data.rows).toEqual([]);
  });
});
