import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { SponsorGroupView } from '../miniprogram/utils/sponsor';

const mocks = vi.hoisted(() => ({
  listSponsors: vi.fn(),
  showToast: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  listSponsors: mocks.listSponsors,
}));

interface TestPage {
  data: {
    loading: boolean;
    error: string;
    groups: SponsorGroupView[];
  };
  load(silent: boolean): Promise<void>;
  retry(): void;
  onLogoError(event: unknown): void;
  setData(patch: Record<string, unknown>): void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/sponsor/index');
});

beforeEach(() => {
  mocks.listSponsors.mockReset();
  mocks.showToast.mockReset();
  vi.stubGlobal('wx', {
    hideShareMenu: vi.fn(),
    stopPullDownRefresh: vi.fn(),
    showToast: mocks.showToast,
  });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function pageInstance(): TestPage {
  const config = pageConfig as unknown as Record<string, unknown> & {
    data: Record<string, unknown>;
  };
  const page = Object.create(config) as TestPage;
  page.data = { ...config.data } as TestPage['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

describe('MP18 赞助墙', () => {
  it('加载公开分组并映射中文等级', async () => {
    mocks.listSponsors.mockResolvedValue({
      groups: [
        {
          tier: 0,
          tierLabel: 'PLATINUM',
          items: [
            {
              id: 1,
              name: '云河体育',
              tier: 0,
              tierLabel: 'PLATINUM',
              logoUrl: 'mock://oss/1.png',
              description: '长期支持',
            },
          ],
        },
      ],
    });

    const page = pageInstance();
    await page.load(false);

    expect(page.data.loading).toBe(false);
    expect(page.data.error).toBe('');
    expect(page.data.groups[0].name).toBe('白金赞助');
    expect(page.data.groups[0].items[0]).toMatchObject({
      name: '云河体育',
      hasDescription: true,
      logoBroken: false,
    });
  });

  it('加载失败展示重试态，Logo 失败标记占位', async () => {
    mocks.listSponsors.mockRejectedValueOnce(new Error('boom'));
    const page = pageInstance();
    await page.load(false);
    expect(page.data.error).toBe('赞助商加载失败，请稍后重试');

    mocks.listSponsors.mockResolvedValue({
      groups: [
        {
          tier: 2,
          tierLabel: 'SPECIAL_SUPPORT',
          items: [
            {
              id: 2,
              name: '老街咖啡',
              tier: 2,
              tierLabel: 'SPECIAL_SUPPORT',
              logoUrl: 'mock://oss/2.png',
              description: '',
            },
          ],
        },
      ],
    });
    await page.load(false);
    page.onLogoError({ currentTarget: { dataset: { group: 0, id: 2 } } });
    expect(page.data.groups[0].items[0].logoBroken).toBe(true);
  });
});
