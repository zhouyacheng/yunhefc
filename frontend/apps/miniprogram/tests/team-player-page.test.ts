import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

const mocks = vi.hoisted(() => ({
  fetchPlayerMatches: vi.fn(),
  fetchSeasonOptions: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => mocks);

const captured = vi.hoisted(() => ({
  page: null as unknown,
  navigateTo: vi.fn(),
}));

interface PageInstance {
  onMatchTap: (event: { currentTarget: { dataset: { id: number | string } } }) => void;
}

beforeAll(async () => {
  (globalThis as unknown as { Page: (config: unknown) => void }).Page = (config) => {
    captured.page = config;
  };
  await import('../miniprogram/pages/team-player/index');
});

function pageInstance(): PageInstance {
  return Object.create(captured.page as Record<string, unknown>) as PageInstance;
}

beforeEach(() => {
  captured.navigateTo.mockReset();
  vi.stubGlobal('wx', { navigateTo: captured.navigateTo });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('MP20 球员个人比赛数据：逐场行点击', () => {
  it('点击跳转到对应比赛详情', () => {
    pageInstance().onMatchTap({ currentTarget: { dataset: { id: 1002 } } });
    expect(captured.navigateTo).toHaveBeenCalledWith({
      url: '/pages/match-detail/index?id=1002',
    });
  });

  it('非法比赛 id 不跳转', () => {
    pageInstance().onMatchTap({ currentTarget: { dataset: { id: 'abc' } } });
    expect(captured.navigateTo).not.toHaveBeenCalled();
  });
});
