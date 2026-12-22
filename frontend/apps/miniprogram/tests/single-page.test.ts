import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { refreshUnreadBadge } from '../miniprogram/utils/notifications';
import { clearSession, sessionReady } from '../miniprogram/utils/session';
import { SHARE_SINGLE_PAGE_SCENE, isShareSinglePage } from '../miniprogram/utils/single-page';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('朋友圈单页模式识别', () => {
  it('场景值 1154 判定为单页模式', () => {
    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => ({ scene: SHARE_SINGLE_PAGE_SCENE }),
    });
    expect(isShareSinglePage()).toBe(true);
  });

  it('缺少 getEnterOptionsSync 时回退 getLaunchOptionsSync', () => {
    vi.stubGlobal('wx', {
      getLaunchOptionsSync: () => ({ scene: SHARE_SINGLE_PAGE_SCENE }),
    });
    expect(isShareSinglePage()).toBe(true);
  });

  it('普通场景或接口异常按非单页处理', () => {
    vi.stubGlobal('wx', { getEnterOptionsSync: () => ({ scene: 1001 }) });
    expect(isShareSinglePage()).toBe(false);

    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => {
        throw new Error('boom');
      },
    });
    expect(isShareSinglePage()).toBe(false);
  });
});

describe('单页模式下的会话与角标', () => {
  beforeEach(() => {
    clearSession();
  });

  it('sessionReady 直接返回 null，不请求会话也不调用 wx.login', async () => {
    const login = vi.fn();
    const request = vi.fn();
    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => ({ scene: SHARE_SINGLE_PAGE_SCENE }),
      login,
      request,
      getStorageSync: () => undefined,
    });

    expect(await sessionReady()).toBeNull();
    expect(login).not.toHaveBeenCalled();
    expect(request).not.toHaveBeenCalled();
  });

  it('refreshUnreadBadge 不调用被禁用的 tabBar 接口', async () => {
    const removeTabBarBadge = vi.fn();
    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => ({ scene: SHARE_SINGLE_PAGE_SCENE }),
      removeTabBarBadge,
    });

    expect(await refreshUnreadBadge()).toBe(0);
    expect(removeTabBarBadge).not.toHaveBeenCalled();
  });
});
