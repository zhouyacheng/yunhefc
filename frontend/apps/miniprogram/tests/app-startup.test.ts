import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { SHARE_SINGLE_PAGE_SCENE } from '../miniprogram/utils/single-page';

const mocks = vi.hoisted(() => ({
  checkMinVersion: vi.fn(async () => false),
  sessionReady: vi.fn(async () => null),
  refreshUnreadBadge: vi.fn(async () => 0),
}));

vi.mock('../miniprogram/utils/version-check', () => ({
  checkMinVersion: mocks.checkMinVersion,
}));
vi.mock('../miniprogram/utils/session', () => ({ sessionReady: mocks.sessionReady }));
vi.mock('../miniprogram/utils/notifications', () => ({
  refreshUnreadBadge: mocks.refreshUnreadBadge,
}));

interface AppConfig {
  onLaunch(): void;
  onShow(): void;
  onHide(): void;
}

async function loadApp(scene: number): Promise<AppConfig> {
  vi.resetModules();
  vi.stubGlobal('wx', { getEnterOptionsSync: () => ({ scene }) });
  let registered: AppConfig | undefined;
  vi.stubGlobal('App', (config: AppConfig) => {
    registered = config;
  });
  await import('../miniprogram/app');
  if (!registered) {
    throw new Error('App 未注册');
  }
  return registered;
}

describe('小程序启动流程', () => {
  beforeEach(() => {
    mocks.checkMinVersion.mockClear();
    mocks.sessionReady.mockClear();
    mocks.refreshUnreadBadge.mockClear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('朋友圈单页模式跳过版本检测与会话探测', async () => {
    const app = await loadApp(SHARE_SINGLE_PAGE_SCENE);

    app.onLaunch();
    expect(mocks.checkMinVersion).not.toHaveBeenCalled();
    expect(mocks.sessionReady).not.toHaveBeenCalled();
    app.onHide();
  });

  it('普通启动执行版本检测与会话探测', async () => {
    const app = await loadApp(1001);

    app.onLaunch();
    expect(mocks.checkMinVersion).toHaveBeenCalledTimes(1);
    expect(mocks.sessionReady).toHaveBeenCalledTimes(1);
    app.onHide();
  });
});
