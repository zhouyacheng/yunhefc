// 朋友圈分享打开小程序时进入「单页模式」，场景值固定 1154：无登录态，且 wx.login、路由、
// 分享菜单、tabBar 等接口与组件被禁用（调用会弹「请前往小程序使用完整服务」）。
export const SHARE_SINGLE_PAGE_SCENE = 1154;

/** 当前是否处于朋友圈分享的单页模式；接口缺失或异常时按普通模式处理。 */
export function isShareSinglePage(): boolean {
  try {
    if (typeof wx === 'undefined') {
      return false;
    }
    const options =
      typeof wx.getEnterOptionsSync === 'function'
        ? wx.getEnterOptionsSync()
        : typeof wx.getLaunchOptionsSync === 'function'
          ? wx.getLaunchOptionsSync()
          : null;
    return options?.scene === SHARE_SINGLE_PAGE_SCENE;
  } catch {
    return false;
  }
}
