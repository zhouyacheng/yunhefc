// 切 Tab 首访目标页时，WebView 冷创建会先闪出一帧纯白原生底；页面切换过快或预加载环境被回收时也会重新创建。
// 安卓由框架默认在 onReady 200ms 后预加载下个页面；iOS/开发者工具不自动预热，由页面显示后延迟手动触发，
// 页面隐藏时若预热尚未执行则立即补一次。低版本基础库无此 API 时静默跳过。

export const WEBVIEW_PRELOAD_DELAY_MS = 200;

let preloadTimer: ReturnType<typeof setTimeout> | null = null;

function isAndroid(): boolean {
  if (typeof wx === 'undefined') {
    return false;
  }
  try {
    if (typeof wx.getDeviceInfo === 'function') {
      return wx.getDeviceInfo().platform === 'android';
    }
    if (typeof wx.getSystemInfoSync === 'function') {
      return wx.getSystemInfoSync().platform === 'android';
    }
  } catch {
    // 读取设备信息失败按非安卓处理，预热失败不影响页面切换。
  }
  return false;
}

function preloadNextWebview(): void {
  if (typeof wx === 'undefined' || typeof wx.preloadWebview !== 'function') {
    return;
  }
  try {
    wx.preloadWebview({ fail: () => undefined });
  } catch {
    // 不支持的平台或基础库静默忽略。
  }
}

/** 页面 onShow 后调用：让开首屏渲染与取数，再预热下一个页面 WebView。 */
export function scheduleWebviewPreload(): void {
  if (isAndroid()) {
    return;
  }
  cancelWebviewPreload();
  preloadTimer = setTimeout(() => {
    preloadTimer = null;
    preloadNextWebview();
  }, WEBVIEW_PRELOAD_DELAY_MS);
}

/** 页面 onHide 时调用：若预热尚未触发（切页过快），立即补一次，尽量赶在目标页创建前。 */
export function flushWebviewPreload(): void {
  if (preloadTimer === null) {
    return;
  }
  cancelWebviewPreload();
  preloadNextWebview();
}

export function cancelWebviewPreload(): void {
  if (preloadTimer !== null) {
    clearTimeout(preloadTimer);
    preloadTimer = null;
  }
}
