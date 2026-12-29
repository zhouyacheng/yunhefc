import type { MessagePublic } from '@yunhefc/shared';
import { afterEach, describe, expect, it } from 'vitest';

import {
  cachedNoticeFor,
  clearNoticeCache,
  noticeOnEnter,
  storeNotice,
} from './notice-cache';

const message = (id: number): MessagePublic => ({
  id,
  title: `公告 ${id}`,
  content: `内容 ${id}`,
  publishedAt: null,
});

afterEach(() => {
  clearNoticeCache();
});

describe('notice cache', () => {
  it('按用户返回最近一次成功拉取的公告', () => {
    storeNotice(1, [message(11)]);

    expect(cachedNoticeFor(1)).toEqual([message(11)]);
  });

  it('不同用户或未登录不共享缓存', () => {
    storeNotice(1, [message(11)]);

    expect(cachedNoticeFor(2)).toEqual([]);
    expect(cachedNoticeFor(null)).toEqual([]);
    expect(cachedNoticeFor(undefined)).toEqual([]);
  });

  it('清空后不再返回缓存', () => {
    storeNotice(1, [message(11)]);
    clearNoticeCache();

    expect(cachedNoticeFor(1)).toEqual([]);
  });

  it('进入页面先用当前用户缓存渲染首帧，登录页不展示公告', () => {
    storeNotice(1, [message(11)]);

    expect(noticeOnEnter(1, false)).toEqual([message(11)]);
    expect(noticeOnEnter(2, false)).toEqual([]);
    expect(noticeOnEnter(1, true)).toEqual([]);
    expect(noticeOnEnter(null, false)).toEqual([]);
  });
});
