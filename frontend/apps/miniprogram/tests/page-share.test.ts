import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest';

import {
  ACTIVITY_SHARE_COVER_FALLBACK,
  ACTIVITY_TIMELINE_COVER,
} from '../miniprogram/utils/activity-share-cover';
import { inviteLandingPath } from '../miniprogram/utils/invite';
import {
  MATCH_TIMELINE_COVER,
  SHARE_COVER_FALLBACK,
} from '../miniprogram/utils/match-invite-cover';
import {
  SHARE_DEFAULT_IMAGE,
  activityShareCoverUrl,
  matchShareCoverUrl,
} from '../miniprogram/utils/share';

type PageConfig = Record<string, unknown> & { data: Record<string, unknown> };

const pages: Record<string, PageConfig> = {};

const SHARE_PAGES: Array<{ key: string; file: string; load: () => Promise<unknown> }> = [
  { key: 'home', file: 'pages/home/index.ts', load: () => import('../miniprogram/pages/home/index') },
  {
    key: 'schedule',
    file: 'pages/schedule/index.ts',
    load: () => import('../miniprogram/pages/schedule/index'),
  },
  { key: 'team', file: 'pages/team/index.ts', load: () => import('../miniprogram/pages/team/index') },
  {
    key: 'team-player',
    file: 'pages/team-player/index.ts',
    load: () => import('../miniprogram/pages/team-player/index'),
  },
  {
    key: 'leaderboard',
    file: 'pages/leaderboard/index.ts',
    load: () => import('../miniprogram/pages/leaderboard/index'),
  },
  {
    key: 'activity',
    file: 'pages/activity/index.ts',
    load: () => import('../miniprogram/pages/activity/index'),
  },
  {
    key: 'activity-detail',
    file: 'pages/activity-detail/index.ts',
    load: () => import('../miniprogram/pages/activity-detail/index'),
  },
  {
    key: 'invite',
    file: 'pages/invite/index.ts',
    load: () => import('../miniprogram/pages/invite/index'),
  },
  {
    key: 'sponsor',
    file: 'pages/sponsor/index.ts',
    load: () => import('../miniprogram/pages/sponsor/index'),
  },
  {
    key: 'match-detail',
    file: 'pages/match-detail/index.ts',
    load: () => import('../miniprogram/pages/match-detail/index'),
  },
  {
    key: 'cooperation',
    file: 'packageDashboard/pages/cooperation/index.ts',
    load: () => import('../miniprogram/packageDashboard/pages/cooperation/index'),
  },
];

function pageInstance(key: string, data: Record<string, unknown> = {}) {
  const config = pages[key];
  const page = Object.create(config) as PageConfig & {
    initialSeason?: string;
    onShareAppMessage?: (options?: { from?: string }) => unknown;
    onShareTimeline?: () => unknown;
  };
  page.data = { ...config.data, ...data };
  return page;
}

function readPageSource(file: string): string {
  return readFileSync(fileURLToPath(new URL(`../miniprogram/${file}`, import.meta.url)), 'utf8');
}

beforeAll(async () => {
  vi.stubGlobal('wx', {
    getEnterOptionsSync: () => ({ scene: 1001 }),
    showShareMenu: vi.fn(),
    hideShareMenu: vi.fn(),
  });
  for (const page of SHARE_PAGES) {
    vi.stubGlobal('Page', (config: PageConfig) => {
      pages[page.key] = config;
    });
    await page.load();
  }
});

afterAll(() => {
  vi.unstubAllGlobals();
});

describe('公开内容页分享', () => {
  it.each([
    ['home', '云河FC', '/pages/home/index'],
    ['schedule', '赛程 · 云河FC', '/pages/schedule/index'],
    ['team', '球队 · 云河FC', '/pages/team/index'],
    ['activity', '活动 · 云河FC', '/pages/activity/index'],
    ['sponsor', '赞助商 · 云河FC', '/pages/sponsor/index'],
    ['cooperation', '相互配合 · 云河FC', '/packageDashboard/pages/cooperation/index'],
  ])('%s 支持转发给朋友与分享到朋友圈', (key, title, path) => {
    const page = pageInstance(key);

    expect(page.onShareAppMessage?.()).toEqual({ title, path });
    expect(page.onShareTimeline?.()).toEqual({
      title,
      query: '',
      imageUrl: SHARE_DEFAULT_IMAGE,
    });
  });

  it('team-player 分享携带球员与赛季参数', () => {
    const page = pageInstance('team-player', {
      playerId: 12,
      seasons: ['2026', '2025'],
      seasonIndex: 0,
      view: { player: { name: '张三' } },
    });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '张三 · 球员数据',
      path: '/pages/team-player/index?playerId=12&season=2026',
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '张三 · 球员数据',
      query: 'playerId=12&season=2026',
      imageUrl: SHARE_DEFAULT_IMAGE,
    });
  });

  it('team-player 无效 playerId 时回退球队页', () => {
    const page = pageInstance('team-player', {
      playerId: 0,
      seasons: ['2026'],
      seasonIndex: 0,
      view: null,
    });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '球队 · 云河FC',
      path: '/pages/team/index',
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '球队 · 云河FC',
      query: '',
      imageUrl: SHARE_DEFAULT_IMAGE,
    });
  });

  it('team-player 球员不存在（404）时同样回退球队页', () => {
    const page = pageInstance('team-player', {
      playerId: 12,
      seasons: ['2026'],
      seasonIndex: 0,
      view: null,
      notFound: true,
    });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '球队 · 云河FC',
      path: '/pages/team/index',
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '球队 · 云河FC',
      query: '',
      imageUrl: SHARE_DEFAULT_IMAGE,
    });
  });

  it('leaderboard 分享携带当前赛季', () => {
    const page = pageInstance('leaderboard', { windowKey: '2025' });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '排行榜 · 2025 赛季',
      path: '/pages/leaderboard/index?season=2025',
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '排行榜 · 2025 赛季',
      query: 'season=2025',
      imageUrl: SHARE_DEFAULT_IMAGE,
    });
  });

  it('leaderboard 无赛季时使用兜底标题与无参路径', () => {
    const page = pageInstance('leaderboard', { windowKey: '' });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '排行榜 · 云河FC',
      path: '/pages/leaderboard/index',
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '排行榜 · 云河FC',
      query: '',
      imageUrl: SHARE_DEFAULT_IMAGE,
    });
  });

  it('activity-detail 朋友圈使用后端生成的 1:1 活动封面', () => {
    const page = pageInstance('activity-detail', {
      id: 7,
      activity: { title: '周末聚餐' },
      shareCoverPath: '/tmp/activity-cover.png',
      shareCoverReady: true,
    });

    expect(page.onShareTimeline?.()).toEqual({
      title: '周末聚餐 · 活动邀请',
      query: 'id=7',
      imageUrl: activityShareCoverUrl(7, '1x1'),
    });
  });

  it('activity-detail 活动未加载时朋友圈回退静态 1:1 封面', () => {
    const page = pageInstance('activity-detail', { id: 7, activity: null });

    expect(page.onShareTimeline?.()).toEqual({
      title: '云河FC 活动',
      query: 'id=7',
      imageUrl: ACTIVITY_TIMELINE_COVER,
    });
  });

  it('invite 转发与朋友圈携带编码后的 token 与后端比赛封面', () => {
    const page = pageInstance('invite', {
      token: 'a/b',
      invite: { matchId: 1005 },
      matchView: { title: '周六队内赛' },
    });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '周六队内赛 · 比赛邀请',
      path: inviteLandingPath('a/b'),
      imageUrl: matchShareCoverUrl(1005, '5x4'),
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '周六队内赛 · 比赛邀请',
      query: 'token=a%2Fb',
      imageUrl: matchShareCoverUrl(1005, '1x1'),
    });
  });

  it('invite 未加载或未关联比赛时转发与朋友圈回退站点静态封面', () => {
    const page = pageInstance('invite', { token: 'tok', invite: null, matchView: null });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '比赛 · 比赛邀请',
      path: inviteLandingPath('tok'),
      imageUrl: SHARE_COVER_FALLBACK,
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '比赛 · 比赛邀请',
      query: 'token=tok',
      imageUrl: MATCH_TIMELINE_COVER,
    });
  });

  it('invite 活动邀请转发与朋友圈使用活动封面', () => {
    const page = pageInstance('invite', {
      token: 'act/tok',
      invite: { type: 2, activityId: 7 },
      isActivityInvite: true,
      activityView: { title: '周末聚餐' },
    });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '周末聚餐 · 活动邀请',
      path: inviteLandingPath('act/tok'),
      imageUrl: activityShareCoverUrl(7, '5x4'),
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '周末聚餐 · 活动邀请',
      query: 'token=act%2Ftok',
      imageUrl: activityShareCoverUrl(7, '1x1'),
    });
  });

  it('invite 活动邀请未加载时回退活动静态封面', () => {
    const page = pageInstance('invite', {
      token: 'tok',
      invite: null,
      isActivityInvite: true,
      activityView: null,
    });

    expect(page.onShareAppMessage?.()).toEqual({
      title: '活动 · 活动邀请',
      path: inviteLandingPath('tok'),
      imageUrl: ACTIVITY_SHARE_COVER_FALLBACK,
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '活动 · 活动邀请',
      query: 'token=tok',
      imageUrl: ACTIVITY_TIMELINE_COVER,
    });
  });

  it('match-detail 页面内按钮分享邀请，右上角菜单与朋友圈分享比赛详情并带后端封面', () => {
    const page = pageInstance('match-detail', {
      id: 1005,
      detail: { title: '周六队内赛' },
      inviteCreated: { token: 'tok/1' },
      shareCoverPath: '/tmp/invite-cover.png',
      shareCoverReady: true,
    });

    expect(page.onShareAppMessage?.({ from: 'button' })).toEqual({
      title: '周六队内赛 · 比赛邀请',
      path: inviteLandingPath('tok/1'),
      imageUrl: '/tmp/invite-cover.png',
    });
    expect(page.onShareAppMessage?.({ from: 'menu' })).toEqual({
      title: '周六队内赛 · 云河FC',
      path: '/pages/match-detail/index?id=1005',
      imageUrl: matchShareCoverUrl(1005, '5x4'),
    });
    expect(page.onShareAppMessage?.()).toEqual({
      title: '周六队内赛 · 云河FC',
      path: '/pages/match-detail/index?id=1005',
      imageUrl: matchShareCoverUrl(1005, '5x4'),
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '周六队内赛 · 云河FC',
      query: 'id=1005',
      imageUrl: matchShareCoverUrl(1005, '1x1'),
    });
  });

  it('match-detail 无效 id 时菜单转发回退首页，不生成 id=0 链接', () => {
    const page = pageInstance('match-detail', {
      id: 0,
      detail: null,
      inviteCreated: null,
      shareCoverReady: false,
    });

    expect(page.onShareAppMessage?.({ from: 'menu' })).toEqual({
      title: '比赛 · 云河FC',
      path: '/pages/home/index',
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '比赛 · 云河FC',
      query: '',
      imageUrl: MATCH_TIMELINE_COVER,
    });
  });

  it('match-detail 比赛不存在（404）时菜单转发回退首页', () => {
    const page = pageInstance('match-detail', {
      id: 1005,
      detail: null,
      notFound: true,
      inviteCreated: null,
      shareCoverReady: false,
    });

    expect(page.onShareAppMessage?.({ from: 'menu' })).toEqual({
      title: '比赛 · 云河FC',
      path: '/pages/home/index',
    });
    expect(page.onShareTimeline?.()).toEqual({
      title: '比赛 · 云河FC',
      query: '',
      imageUrl: MATCH_TIMELINE_COVER,
    });
  });

  it('所有开放页加载时启用分享菜单且不再隐藏分享菜单', () => {
    for (const { file } of SHARE_PAGES) {
      const source = readPageSource(file);
      expect(source, file).toContain('enableShareMenu();');
      expect(source, file).not.toContain('hideShareMenu');
    }
  });

  it('无效详情页隐藏朋友圈分享入口', () => {
    for (const file of ['pages/match-detail/index.ts', 'pages/team-player/index.ts']) {
      expect(readPageSource(file), file).toContain('hideTimelineShare();');
    }
  });
});
