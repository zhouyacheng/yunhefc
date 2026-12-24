import { afterAll, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ACTIVITY_SHARE_COVER_FALLBACK } from '../miniprogram/utils/activity-share-cover';
import type { GuardedLoads } from '../miniprogram/utils/guarded-load';

const mocks = vi.hoisted(() => ({
  generate: vi.fn(),
  getUser: vi.fn<() => unknown>(() => null),
  recordActivityShare: vi.fn(),
  createActivityInvite: vi.fn(),
}));

vi.mock('../miniprogram/utils/share-cover', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../miniprogram/utils/share-cover')>();
  return { ...actual, generateShareCover: mocks.generate };
});

const sessionReady = vi.hoisted(() => vi.fn(async () => null));
vi.mock('../miniprogram/utils/session', () => ({
  sessionReady,
  getUser: mocks.getUser,
  getPlayer: vi.fn(() => null),
  getPermissions: vi.fn(() => []),
}));

vi.mock('../miniprogram/utils/api-client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../miniprogram/utils/api-client')>();
  return {
    ...actual,
    recordActivityShare: mocks.recordActivityShare,
    createActivityInvite: mocks.createActivityInvite,
  };
});

const BASE_ACTIVITY = {
  id: 1,
  title: '周末聚餐',
  startAt: '2026-11-28T18:00:00+08:00',
  endAt: '2026-11-28T21:00:00+08:00',
  location: '聚龙足球场',
  signupCount: 12,
  capacity: 50,
  signupDeadline: '2026-11-27T20:00:00+08:00',
  costPerPerson: 50,
  signupOpen: true,
};

interface PageMethods {
  guardedLoads(): GuardedLoads;
  prepareShareCover(): Promise<void>;
  shareTitle(): string;
  shareImage(): string;
  shareCoverUrl(ratio: '5x4' | '1x1'): string | null;
  reportShare(): void;
  openShare(): void;
  closeInvite(): void;
  submitInvite(event: { detail: unknown }): Promise<void>;
  onShareAppMessage(options?: { from?: string }): unknown;
  onShareTimeline(): unknown;
}

interface TestPage extends PageMethods {
  data: Record<string, unknown>;
  loadRegistry: GuardedLoads | null;
  setData(patch: Record<string, unknown>): void;
}

let pageConfig!: PageMethods & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/activity-detail/index');
});

afterAll(() => {
  vi.unstubAllGlobals();
});

beforeEach(() => {
  mocks.generate.mockReset();
  mocks.getUser.mockReset();
  mocks.getUser.mockReturnValue(null);
  mocks.recordActivityShare.mockReset();
  mocks.createActivityInvite.mockReset();
});

function makePage(overrides: Record<string, unknown> = {}): TestPage {
  const page = Object.create(pageConfig) as TestPage;
  page.data = {
    ...pageConfig.data,
    activity: BASE_ACTIVITY,
    shareCoverPath: ACTIVITY_SHARE_COVER_FALLBACK,
    shareCoverReady: false,
    ...overrides,
  };
  page.loadRegistry = null;
  page.setData = (patch) => {
    Object.assign(page.data, patch);
  };
  return page;
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((done) => {
    resolve = done;
  });
  return { promise, resolve };
}

describe('MP11 share cover state', () => {
  it('starts with the placeholder state until the cover is ready', () => {
    expect(pageConfig.data.shareCoverReady).toBe(false);
    expect(pageConfig.data.shareCoverPath).toBe(ACTIVITY_SHARE_COVER_FALLBACK);
  });

  it('marks the cover ready after generation', async () => {
    mocks.generate.mockResolvedValueOnce('/tmp/new.png');
    const page = makePage();

    await page.prepareShareCover();

    expect(mocks.generate).toHaveBeenCalledWith(
      '#activity-share-cover',
      expect.any(Function),
      ACTIVITY_SHARE_COVER_FALLBACK,
    );
    expect(page.data.shareCoverPath).toBe('/tmp/new.png');
    expect(page.data.shareCoverReady).toBe(true);
  });

  it('keeps the previous cover usable while regenerating', async () => {
    const pending = deferred<string>();
    mocks.generate.mockReturnValueOnce(pending.promise);
    const page = makePage({ shareCoverPath: '/tmp/old.png', shareCoverReady: true });

    const generation = page.prepareShareCover();
    expect(page.data.shareCoverPath).toBe('/tmp/old.png');
    expect(page.data.shareCoverReady).toBe(true);

    pending.resolve('/tmp/new.png');
    await generation;

    expect(page.data.shareCoverPath).toBe('/tmp/new.png');
    expect(page.data.shareCoverReady).toBe(true);
  });

  it('discards a stale generation result', async () => {
    const first = deferred<string>();
    const second = deferred<string>();
    mocks.generate.mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise);
    const page = makePage();

    const stale = page.prepareShareCover();
    const latest = page.prepareShareCover();
    second.resolve('/tmp/latest.png');
    await latest;
    first.resolve('/tmp/stale.png');
    await stale;

    expect(page.data.shareCoverPath).toBe('/tmp/latest.png');
  });

  it('marks the cover ready with the static fallback when generation falls back', async () => {
    mocks.generate.mockResolvedValueOnce(ACTIVITY_SHARE_COVER_FALLBACK);
    const page = makePage();

    await page.prepareShareCover();

    expect(page.data.shareCoverPath).toBe(ACTIVITY_SHARE_COVER_FALLBACK);
    expect(page.data.shareCoverReady).toBe(true);
  });
});

describe('MP11 share audit', () => {
  it('reports friend share when logged in', () => {
    mocks.getUser.mockReturnValue({ id: 7, status: 1 });
    mocks.recordActivityShare.mockResolvedValue({ shared: true });
    const page = makePage({ id: 7 });

    page.onShareAppMessage();

    expect(mocks.recordActivityShare).toHaveBeenCalledWith(7);
  });

  it('reports timeline share when logged in', () => {
    mocks.getUser.mockReturnValue({ id: 7, status: 1 });
    mocks.recordActivityShare.mockResolvedValue({ shared: true });
    const page = makePage({ id: 7 });

    page.onShareTimeline();

    expect(mocks.recordActivityShare).toHaveBeenCalledWith(7);
  });

  it('skips audit for anonymous shares', () => {
    const page = makePage({ id: 7 });

    page.onShareAppMessage();
    page.onShareTimeline();

    expect(mocks.recordActivityShare).not.toHaveBeenCalled();
  });

  it('skips audit for pending accounts', () => {
    mocks.getUser.mockReturnValue({ id: 7, status: 0 });
    const page = makePage({ id: 7 });

    page.onShareAppMessage();
    page.onShareTimeline();

    expect(mocks.recordActivityShare).not.toHaveBeenCalled();
  });

  it('keeps share content when reporting fails', async () => {
    mocks.getUser.mockReturnValue({ id: 7, status: 1 });
    mocks.recordActivityShare.mockRejectedValue(new Error('network'));
    const page = makePage({ id: 7 });

    expect(page.onShareAppMessage()).toMatchObject({
      title: '周末聚餐 · 活动邀请',
      path: '/pages/activity-detail/index?id=7',
    });
    await Promise.resolve();
    expect(mocks.recordActivityShare).toHaveBeenCalledWith(7);
  });

  it('skips audit in timeline single-page mode even with cached user', () => {
    mocks.getUser.mockReturnValue({ id: 7, status: 1 });
    vi.stubGlobal('wx', { getEnterOptionsSync: () => ({ scene: 1154 }) });
    try {
      const page = makePage({ id: 7 });

      page.onShareAppMessage();
      page.onShareTimeline();

      expect(mocks.recordActivityShare).not.toHaveBeenCalled();
    } finally {
      vi.unstubAllGlobals();
    }
  });
});

describe('MP11 活动邀请分享', () => {
  it('opens the invite sheet only for authenticated active users', () => {
    const login = vi.fn();
    vi.stubGlobal('wx', { navigateTo: login, showToast: vi.fn() });
    try {
      const anonymous = makePage({ authenticated: false, pending: false });
      anonymous.openShare();
      expect(anonymous.data.inviteOpen).toBe(false);
      expect(login).toHaveBeenCalledWith({ url: '/pages/login/index' });

      const pending = makePage({ authenticated: true, pending: true });
      pending.openShare();
      expect(pending.data.inviteOpen).toBe(false);

      const active = makePage({ authenticated: true, pending: false });
      active.openShare();
      expect(active.data.inviteOpen).toBe(true);
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('creates an expiring activity invite and shares it from the sheet button', async () => {
    mocks.createActivityInvite.mockResolvedValue({
      inviteUrl: 'https://example.com/invite/abc',
      token: 'abc',
      expiresAt: '2026-12-31T20:00:00+08:00',
    });
    const page = makePage({ id: 7, authenticated: true, pending: false });
    await page.submitInvite({ detail: { expiresInDays: 14 } });

    expect(mocks.createActivityInvite).toHaveBeenCalledWith(7, { expiresInDays: 14 });
    expect((page.data.inviteCreated as { token: string }).token).toBe('abc');
    expect(page.onShareAppMessage({ from: 'button' })).toMatchObject({
      title: '周末聚餐 · 活动邀请',
      path: '/pages/invite/index?token=abc',
    });
    expect(page.onShareAppMessage({ from: 'menu' })).toMatchObject({
      path: '/pages/activity-detail/index?id=7',
    });
  });

  it('keeps the sheet open with an error when invite creation fails', async () => {
    mocks.createActivityInvite.mockRejectedValue(new Error('network'));
    const page = makePage({ id: 7, authenticated: true, pending: false });
    await page.submitInvite({ detail: { expiresInDays: 7 } });

    expect(page.data.inviteCreated).toBeNull();
    expect(page.data.inviteError).toBeTruthy();
    expect(page.data.inviteBusy).toBe(false);
  });
});
