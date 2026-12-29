import type { MessagePublic } from '../types/api';

// 与 Web frontend/apps/web/src/features/message/notice-cache.ts 同口径镜像；
// 小程序不依赖 workspace 运行时包，两端各自维护同一套缓存语义。
interface NoticeCache {
  userId: number;
  messages: MessagePublic[];
}

let cached: NoticeCache | null = null;

/** 跨页面实例缓存最近一次成功拉取的公告：切页先用缓存渲染，避免公告条先消失再出现导致整页跳动。 */
export function cachedNoticeFor(userId: number | null | undefined): MessagePublic[] {
  if (userId === null || userId === undefined || !cached || cached.userId !== userId) {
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
