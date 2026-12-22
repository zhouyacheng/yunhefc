import { fetchUnreadNotificationCount } from './api-client';
import { getUser } from './session';
import { isShareSinglePage } from './single-page';

/** tabBar 顺序：首页 0、比赛 1、球队 2、我的 3。 */
const PROFILE_TAB_INDEX = 3;

export function clearUnreadBadge(): void {
  // 单页模式无 tabBar 且 tabBar 接口被禁用，调用会弹「请前往小程序使用完整服务」。
  if (isShareSinglePage()) {
    return;
  }
  wx.removeTabBarBadge({ index: PROFILE_TAB_INDEX, fail: () => undefined });
}

/** 刷新「我的」角标；未登录返回 0，请求失败返回 null（未知）。 */
export async function refreshUnreadBadge(): Promise<number | null> {
  if (isShareSinglePage()) {
    return 0;
  }
  if (!getUser()) {
    clearUnreadBadge();
    return 0;
  }
  try {
    const count = await fetchUnreadNotificationCount();
    if (count > 0) {
      wx.setTabBarBadge({
        index: PROFILE_TAB_INDEX,
        text: count > 99 ? '99+' : String(count),
        fail: () => undefined,
      });
    } else {
      clearUnreadBadge();
    }
    return count;
  } catch {
    return null;
  }
}
