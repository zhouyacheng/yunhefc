import type { MessagePublic } from '@yunhefc/shared';

// 与小程序 miniprogram/utils/notice-cache.ts 同口径镜像（小程序不依赖 workspace 运行时包）。
interface NoticeCache {
  userId: number;
  messages: MessagePublic[];
}

let cached: NoticeCache | null = null;

/** 跨路由缓存最近一次成功拉取的公告：切页先用缓存渲染，避免公告条先消失再出现导致内容跳动。 */
export function cachedNoticeFor(userId: number | null | undefined): MessagePublic[] {
  if (userId == null || !cached || cached.userId !== userId) {
    return [];
  }
  return cached.messages;
}

export function storeNotice(userId: number, messages: MessagePublic[]): void {
  cached = { userId, messages };
}

export function clearNoticeCache(): void {
  cached = null;
}

/** 进入页面时的首帧公告：登录页不展示，其余路由按当前用户返回缓存。 */
export function noticeOnEnter(
  userId: number | null | undefined,
  isLoginRoute: boolean,
): MessagePublic[] {
  return isLoginRoute ? [] : cachedNoticeFor(userId);
}
