import { refreshUnreadBadge } from './utils/notifications';
import { sessionReady } from './utils/session';
import { isShareSinglePage } from './utils/single-page';
import { checkMinVersion } from './utils/version-check';

const BADGE_INTERVAL_MS = 60_000;

let badgeTimer: ReturnType<typeof setInterval> | undefined;

function startBadgePolling(): void {
  // 单页模式不渲染 tabBar，且 tabBar 接口被禁用，不启动未读角标轮询。
  if (isShareSinglePage()) {
    return;
  }
  if (badgeTimer === undefined) {
    badgeTimer = setInterval(() => {
      void refreshUnreadBadge();
    }, BADGE_INTERVAL_MS);
  }
}

function stopBadgePolling(): void {
  if (badgeTimer !== undefined) {
    clearInterval(badgeTimer);
    badgeTimer = undefined;
  }
}

App({
  onLaunch() {
    // 朋友圈单页模式无登录态，跳过会话探测与角标刷新。
    if (isShareSinglePage()) {
      return;
    }
    // 启动先静默探测会话；未登录则静默 wx.login。
    // 未绑定时只保留 bindTicket，不强制跳转手机绑定页，公开内容仍可匿名浏览。
    void sessionReady().then(() => refreshUnreadBadge());
    // 最低可用版本检测（免登录公开接口）；低于最低版本时弹强制更新提示。
    void checkMinVersion();
    startBadgePolling();
  },

  onShow() {
    startBadgePolling();
  },

  onHide() {
    stopBadgePolling();
  },
});
