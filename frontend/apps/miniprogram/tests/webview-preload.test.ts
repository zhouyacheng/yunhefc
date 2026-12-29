import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import {
  cancelWebviewPreload,
  flushWebviewPreload,
  scheduleWebviewPreload,
  WEBVIEW_PRELOAD_DELAY_MS,
} from '../miniprogram/utils/webview-preload';

const preloadWebview = vi.fn();

function stubDevice(platform: string, preload: unknown = preloadWebview): void {
  vi.stubGlobal('wx', {
    getDeviceInfo: () => ({ platform }),
    preloadWebview: preload,
  });
}

beforeEach(() => {
  vi.useFakeTimers();
  preloadWebview.mockReset();
  stubDevice('ios');
});

afterEach(() => {
  cancelWebviewPreload();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

describe('Tab 页 WebView 预热', () => {
  it('非安卓平台在显示后延迟预热下一个页面 WebView', () => {
    scheduleWebviewPreload();
    vi.advanceTimersByTime(WEBVIEW_PRELOAD_DELAY_MS - 1);
    expect(preloadWebview).not.toHaveBeenCalled();

    vi.advanceTimersByTime(1);
    expect(preloadWebview).toHaveBeenCalledTimes(1);
    expect(preloadWebview).toHaveBeenCalledWith({ fail: expect.any(Function) });
  });

  it('再次显示时重新计时，只预热一次', () => {
    scheduleWebviewPreload();
    vi.advanceTimersByTime(100);
    scheduleWebviewPreload();
    vi.advanceTimersByTime(WEBVIEW_PRELOAD_DELAY_MS - 1);
    expect(preloadWebview).not.toHaveBeenCalled();

    vi.advanceTimersByTime(1);
    expect(preloadWebview).toHaveBeenCalledTimes(1);
  });

  it('未到延迟就切走时，隐藏立即补一次预热', () => {
    scheduleWebviewPreload();
    flushWebviewPreload();
    expect(preloadWebview).toHaveBeenCalledTimes(1);

    vi.advanceTimersByTime(WEBVIEW_PRELOAD_DELAY_MS);
    expect(preloadWebview).toHaveBeenCalledTimes(1);
  });

  it('预热已触发后隐藏不重复调用', () => {
    scheduleWebviewPreload();
    vi.advanceTimersByTime(WEBVIEW_PRELOAD_DELAY_MS);
    flushWebviewPreload();
    expect(preloadWebview).toHaveBeenCalledTimes(1);
  });

  it('安卓保留框架默认预加载，不手动预热', () => {
    stubDevice('android');
    scheduleWebviewPreload();
    vi.advanceTimersByTime(WEBVIEW_PRELOAD_DELAY_MS);
    flushWebviewPreload();
    expect(preloadWebview).not.toHaveBeenCalled();
  });

  it('低版本基础库没有 preloadWebview 时不报错', () => {
    stubDevice('ios', undefined);
    scheduleWebviewPreload();
    expect(() => vi.advanceTimersByTime(WEBVIEW_PRELOAD_DELAY_MS)).not.toThrow();
  });
});
