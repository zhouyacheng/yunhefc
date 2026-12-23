import { afterEach, describe, expect, it, vi } from 'vitest';

import { BASE_URL, SHARE_ASSET_BASE } from '../miniprogram/utils/config';
import { SHARE_SINGLE_PAGE_SCENE } from '../miniprogram/utils/single-page';
import {
  SHARE_DEFAULT_IMAGE,
  activityShareCoverUrl,
  enableShareMenu,
  encodeShareQuery,
  friendShareOf,
  hideTimelineShare,
  matchShareCoverUrl,
  shareToFriend,
  shareToTimeline,
  timelineShareOf,
} from '../miniprogram/utils/share';

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('小程序分享工具', () => {
  it('拼接 query 时跳过空值并逐项编码', () => {
    expect(
      encodeShareQuery({
        id: 1005,
        season: '2026',
        token: 'a/b c',
        empty: '',
        missing: undefined,
        none: null,
      }),
    ).toBe('id=1005&season=2026&token=a%2Fb%20c');
  });

  it('转发给朋友未传封面时不带 imageUrl，传入时原样返回', () => {
    expect(shareToFriend({ title: '云河FC', path: '/pages/home/index' })).toEqual({
      title: '云河FC',
      path: '/pages/home/index',
    });
    expect(
      shareToFriend({ title: '比赛', path: '/pages/match-detail/index?id=1', imageUrl: '/tmp/c.png' }),
    ).toEqual({ title: '比赛', path: '/pages/match-detail/index?id=1', imageUrl: '/tmp/c.png' });
  });

  it('分享到朋友圈默认使用站点静态品牌 Logo，也允许指定 5:4 封面', () => {
    expect(SHARE_ASSET_BASE).toMatch(/^https?:\/\/.+\/share$/);
    expect(SHARE_DEFAULT_IMAGE).toBe(`${SHARE_ASSET_BASE}/logo-1x1.png`);
    expect(shareToTimeline({ title: '云河FC' })).toEqual({
      title: '云河FC',
      query: '',
      imageUrl: SHARE_DEFAULT_IMAGE,
    });
    expect(
      shareToTimeline({ title: '活动', query: 'id=7', imageUrl: '/tmp/activity.png' }),
    ).toEqual({ title: '活动', query: 'id=7', imageUrl: '/tmp/activity.png' });
  });

  it('动态分享封面地址指向后端封面接口并携带比例', () => {
    expect(BASE_URL).toMatch(/^https?:\/\/.+\/api\/v1\/c$/);
    expect(matchShareCoverUrl(1005, '5x4')).toBe(
      `${BASE_URL}/matches/1005/share-cover?ratio=5x4`,
    );
    expect(matchShareCoverUrl(1005, '1x1')).toBe(
      `${BASE_URL}/matches/1005/share-cover?ratio=1x1`,
    );
    expect(activityShareCoverUrl(7, '1x1')).toBe(
      `${BASE_URL}/activities/7/share-cover?ratio=1x1`,
    );
  });

  it('分享目标统一转为好友与朋友圈内容', () => {
    const target = { title: '球员', path: '/pages/team-player/index?playerId=1', query: 'playerId=1' };

    expect(friendShareOf(target)).toEqual({
      title: '球员',
      path: '/pages/team-player/index?playerId=1',
    });
    expect(timelineShareOf(target, '/tmp/cover.png')).toEqual({
      title: '球员',
      query: 'playerId=1',
      imageUrl: '/tmp/cover.png',
    });
  });

  it('普通模式调用 showShareMenu 同时开启转发与朋友圈', () => {
    const showShareMenu = vi.fn();
    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => ({ scene: 1001 }),
      showShareMenu,
    });

    enableShareMenu();

    expect(showShareMenu).toHaveBeenCalledTimes(1);
    expect(showShareMenu).toHaveBeenCalledWith(
      expect.objectContaining({
        withShareTicket: false,
        menus: ['shareAppMessage', 'shareTimeline'],
      }),
    );
  });

  it('单页模式下不调用被禁用的分享菜单接口', () => {
    const showShareMenu = vi.fn();
    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => ({ scene: SHARE_SINGLE_PAGE_SCENE }),
      showShareMenu,
    });

    enableShareMenu();

    expect(showShareMenu).not.toHaveBeenCalled();
  });

  it('缺少 wx 或 showShareMenu 时静默跳过', () => {
    expect(() => enableShareMenu()).not.toThrow();
    vi.stubGlobal('wx', {});
    expect(() => enableShareMenu()).not.toThrow();
  });

  it('hideTimelineShare 仅隐藏朋友圈并保留转发给朋友', () => {
    const hideShareMenu = vi.fn();
    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => ({ scene: 1001 }),
      hideShareMenu,
    });

    hideTimelineShare();

    expect(hideShareMenu).toHaveBeenCalledTimes(1);
    expect(hideShareMenu).toHaveBeenCalledWith(
      expect.objectContaining({ menus: ['shareTimeline'] }),
    );
  });

  it('单页模式或缺少接口时 hideTimelineShare 静默跳过', () => {
    const hideShareMenu = vi.fn();
    vi.stubGlobal('wx', {
      getEnterOptionsSync: () => ({ scene: SHARE_SINGLE_PAGE_SCENE }),
      hideShareMenu,
    });
    hideTimelineShare();
    expect(hideShareMenu).not.toHaveBeenCalled();

    expect(() => hideTimelineShare()).not.toThrow();
    vi.stubGlobal('wx', {});
    expect(() => hideTimelineShare()).not.toThrow();
  });
});
