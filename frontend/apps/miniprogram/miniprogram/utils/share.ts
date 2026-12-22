// 小程序页面分享：右上角「转发给朋友」与「分享到朋友圈」共用。
// 页面需同时定义 onShareAppMessage 与 onShareTimeline，并在 onLoad 调用 enableShareMenu()
// 显式开启 shareTimeline 菜单（默认仅 shareAppMessage）；单页模式禁用分享菜单接口，跳过调用。
import { shareAsset } from './config';
import { isShareSinglePage } from './single-page';

/** 朋友圈默认封面：站点静态 500×500 品牌 Logo（onShareTimeline 显示比例为 1:1）。 */
export const SHARE_DEFAULT_IMAGE = shareAsset('logo.png');

export interface FriendShareContent {
  title: string;
  path: string;
  imageUrl?: string;
}

export interface TimelineShareContent {
  title: string;
  query?: string;
  imageUrl?: string;
}

type QueryValue = string | number | undefined | null;

/** 拼接分享 query：跳过空值并逐项 URL 编码。 */
export function encodeShareQuery(params: Record<string, QueryValue>): string {
  return Object.entries(params)
    .filter(([, value]) => value !== undefined && value !== null && String(value) !== '')
    .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(String(value))}`)
    .join('&');
}

function callShareMenu(
  method: 'showShareMenu' | 'hideShareMenu',
  options: { menus: string[]; withShareTicket?: boolean },
): void {
  if (isShareSinglePage() || typeof wx === 'undefined') {
    return;
  }
  const api = (wx as unknown as Record<string, unknown>)[method];
  if (typeof api !== 'function') {
    return;
  }
  (api as (options: unknown) => void).call(wx, { ...options, fail: () => undefined });
}

/** 开启右上角「转发给朋友 + 分享到朋友圈」菜单；单页模式下为禁用接口，直接跳过。 */
export function enableShareMenu(): void {
  callShareMenu('showShareMenu', {
    withShareTicket: false,
    menus: ['shareAppMessage', 'shareTimeline'],
  });
}

/** 仅隐藏「分享到朋友圈」（保留「转发给朋友」）；单页模式下为禁用接口，直接跳过。 */
export function hideTimelineShare(): void {
  callShareMenu('hideShareMenu', { menus: ['shareTimeline'] });
}

/** 构造「转发给朋友」返回值；未传 imageUrl 时使用微信默认页面截图。 */
export function shareToFriend({
  title,
  path,
  imageUrl,
}: FriendShareContent): WechatMiniprogram.Page.ICustomShareContent {
  const content: WechatMiniprogram.Page.ICustomShareContent = { title, path };
  if (imageUrl) {
    content.imageUrl = imageUrl;
  }
  return content;
}

/** 构造「分享到朋友圈」返回值；不支持自定义 path，query 附加到当前页面路径。 */
export function shareToTimeline({
  title,
  query,
  imageUrl,
}: TimelineShareContent): WechatMiniprogram.Page.ICustomTimelineContent {
  return {
    title,
    query: query ?? '',
    imageUrl: imageUrl || SHARE_DEFAULT_IMAGE,
  };
}

export interface StaticPageShareHooks {
  onShareAppMessage(): WechatMiniprogram.Page.ICustomShareContent;
  onShareTimeline(): WechatMiniprogram.Page.ICustomTimelineContent;
}

/** 无参公开页的分享钩子对：标题固定、无 query，朋友圈使用默认封面。 */
export function staticPageShare(title: string, path: string): StaticPageShareHooks {
  return {
    onShareAppMessage: () => shareToFriend({ title, path }),
    onShareTimeline: () => shareToTimeline({ title }),
  };
}

/** 带参页的统一分享目标：好友 path 与朋友圈 query 一次算出，避免两钩子各自推导。 */
export interface ShareTarget {
  title: string;
  path: string;
  query: string;
}

export function friendShareOf(target: ShareTarget, imageUrl?: string): WechatMiniprogram.Page.ICustomShareContent {
  return shareToFriend({ title: target.title, path: target.path, imageUrl });
}

export function timelineShareOf(
  target: ShareTarget,
  imageUrl?: string,
): WechatMiniprogram.Page.ICustomTimelineContent {
  return shareToTimeline({ title: target.title, query: target.query, imageUrl });
}
