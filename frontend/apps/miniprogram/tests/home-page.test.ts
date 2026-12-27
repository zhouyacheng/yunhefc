import { existsSync, readFileSync, statSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { MessagePublic } from '../miniprogram/types/api';

const mocks = vi.hoisted(() => ({
  sessionReady: vi.fn(),
  getUser: vi.fn(),
  getPlayer: vi.fn(),
  getPermissions: vi.fn(),
  listRecentMatches: vi.fn(),
  listPosts: vi.fn(),
  fetchMatchDetail: vi.fn(),
  listHomeMessages: vi.fn(),
  fetchHomeMenus: vi.fn(),
  issueAdminTicket: vi.fn(),
  signupMatch: vi.fn(),
  adminEntryUrl: vi.fn(),
  invalidate: vi.fn(),
}));

vi.mock('../miniprogram/utils/api-client', () => ({
  fetchMatchDetail: mocks.fetchMatchDetail,
  issueAdminTicket: mocks.issueAdminTicket,
  listHomeMessages: mocks.listHomeMessages,
  fetchHomeMenus: mocks.fetchHomeMenus,
  listRecentMatches: mocks.listRecentMatches,
  listPosts: mocks.listPosts,
  signupMatch: mocks.signupMatch,
}));

vi.mock('../miniprogram/utils/session', () => ({
  sessionReady: mocks.sessionReady,
  getUser: mocks.getUser,
  getPlayer: mocks.getPlayer,
  getPermissions: mocks.getPermissions,
}));

vi.mock('../miniprogram/utils/admin-entry', () => ({ adminEntryUrl: mocks.adminEntryUrl }));
vi.mock('../miniprogram/utils/invalidation', () => ({ invalidate: mocks.invalidate }));

interface HomePage {
  data: {
    quickEntries: Array<{ icon: string; title: string; url: string }>;
    recentPosts: Array<{ id: number; authorName: string; content: string }>;
    showPosts: boolean;
    canEnterAdmin: boolean;
    noticeMessages: MessagePublic[];
    noticeIndex: number;
  };
  setData(patch: Record<string, unknown>): void;
  bootstrap(): Promise<void>;
  rotateNotice(): void;
  closeNotice(): void;
}

let pageConfig!: Record<string, unknown> & { data: Record<string, unknown> };

beforeAll(async () => {
  vi.stubGlobal('Page', (config: typeof pageConfig) => {
    pageConfig = config;
  });
  await import('../miniprogram/pages/home/index');
});

beforeEach(() => {
  mocks.sessionReady.mockResolvedValue(undefined);
  mocks.getUser.mockReturnValue(null);
  mocks.getPlayer.mockReturnValue(null);
  mocks.getPermissions.mockReturnValue([]);
  mocks.listRecentMatches.mockResolvedValue({
    items: [],
    total: 0,
    page: 1,
    pageSize: 10,
    totalPages: 0,
  });
  mocks.listHomeMessages.mockResolvedValue({ items: [] });
  mocks.listHomeMessages.mockClear();
  mocks.listPosts.mockResolvedValue({
    items: [],
    total: 0,
    page: 1,
    pageSize: 10,
    totalPages: 0,
  });
  mocks.listPosts.mockClear();
  mocks.fetchHomeMenus.mockResolvedValue({
    activities: true,
    ledger: true,
    posts: true,
    sponsors: true,
    votes: true,
    dashboard: true,
    leaderboards: true,
    cooperation: true,
    fixedGroups: true,
    groupingRules: true,
  });
  mocks.fetchHomeMenus.mockClear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

function pageInstance(): HomePage {
  const config = pageConfig as unknown as Record<string, unknown> & {
    data: Record<string, unknown>;
  };
  const page = Object.create(config) as HomePage;
  page.data = { ...config.data } as HomePage['data'];
  page.setData = (patch) => Object.assign(page.data, patch);
  return page;
}

describe('MP06 首页入口', () => {
  it('未登录保留活动与公开赞助入口（不提供账本入口）', async () => {
    const page = pageInstance();
    await page.bootstrap();

    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);
  });

  it('正式球员首页直接展示最近 3 条动态且不再提供动态入口；待审核与外挂不展示', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    const posts = Array.from({ length: 6 }, (_, index) => ({
      id: 100 - index,
      author: { id: 3, name: '张伟', avatarUrl: null },
      content: `动态 ${index + 1}`,
      album: null,
      likeCount: index,
      likedByMe: false,
      createdAt: '2026-11-20T22:10:00+08:00',
    }));
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['content:view:any']);
    mocks.listPosts.mockResolvedValue({
      items: posts,
      total: 6,
      page: 1,
      pageSize: 10,
      totalPages: 1,
    });

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);
    expect(mocks.listPosts).toHaveBeenCalledWith({ page: 1, pageSize: 10 });
    expect(page.data.recentPosts).toHaveLength(3);
    expect(page.data.recentPosts.map((post) => post.id)).toEqual([100, 99, 98]);
    expect(page.data.recentPosts[0]).toMatchObject({ authorName: '张伟', content: '动态 1' });

    mocks.listPosts.mockClear();
    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    await pending.bootstrap();
    expect(pending.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);
    expect(pending.data.recentPosts).toEqual([]);
    expect(mocks.listPosts).not.toHaveBeenCalled();

    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['activity:signup:own']);
    const external = pageInstance();
    await external.bootstrap();
    expect(external.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);
    expect(external.data.recentPosts).toEqual([]);
    expect(mocks.listPosts).not.toHaveBeenCalled();
  });

  it('首页功能菜单「动态」关闭或加载失败时静默隐藏最近动态', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['content:view:any']);

    mocks.fetchHomeMenus.mockResolvedValue({
      activities: true,
      ledger: true,
      posts: false,
      sponsors: true,
      votes: true,
      dashboard: true,
      leaderboards: true,
      cooperation: true,
      fixedGroups: true,
      groupingRules: true,
    });
    const hidden = pageInstance();
    await hidden.bootstrap();
    expect(hidden.data.showPosts).toBe(false);
    expect(hidden.data.recentPosts).toEqual([]);
    expect(mocks.listPosts).not.toHaveBeenCalled();

    mocks.fetchHomeMenus.mockResolvedValue({
      activities: true,
      ledger: true,
      posts: true,
      sponsors: true,
      votes: true,
      dashboard: true,
      leaderboards: true,
      cooperation: true,
      fixedGroups: true,
      groupingRules: true,
    });
    mocks.listPosts.mockRejectedValue(new Error('network'));
    const failed = pageInstance();
    await failed.bootstrap();
    expect(failed.data.recentPosts).toEqual([]);
    expect(failed.data.quickEntries).toContainEqual(
      expect.objectContaining({ title: '活动' }),
    );
  });

  it('正式球员在活动下方追加账本入口；待审核不展示（P-192）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['ledger:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '💰', title: '账本', url: '/pages/ledger/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);

    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    await pending.bootstrap();
    expect(pending.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);

    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['ledger:view:any', 'content:view:any']);
    const all = pageInstance();
    await all.bootstrap();
    expect(all.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '💰', title: '账本', url: '/pages/ledger/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);
  });

  it('MP06 不再提供投票入口，持 vote:view:any 也不展示（P-206）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['vote:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);
  });

  it('固定小组入口仅正式球员与管理员可见（入口位于排行榜下方）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['fixedgroup:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '👥', title: '固定小组', url: '/pages/fixed-groups/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);

    mocks.getUser.mockReturnValue({ ...user, status: 0 });
    const pending = pageInstance();
    await pending.bootstrap();
    expect(pending.data.quickEntries).not.toContainEqual(
      expect.objectContaining({ title: '固定小组' }),
    );
  });

  it('看板入口仅持 dashboard:view:any 的正式球员可见（位于赞助下方）', async () => {
    const user = {
      id: 8,
      name: '李四',
      phoneMasked: '139****0001',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue(['dashboard:view:any']);

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '🎉', title: '活动', url: '/pages/activity/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '📊', title: '看板', url: '/packageDashboard/pages/dashboard/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);

    mocks.getPermissions.mockReturnValue(['vote:view:any']);
    const blocked = pageInstance();
    await blocked.bootstrap();
    expect(blocked.data.quickEntries).not.toContainEqual(
      expect.objectContaining({ title: '看板' }),
    );
  });
  it('首页功能菜单配置隐藏后不展示对应入口，且与权限门禁叠加（P-232）', async () => {
    const user = {
      id: 7,
      name: '张三',
      phoneMasked: '139****0000',
      status: 1,
      statusLabel: 'ACTIVE',
      roles: ['PLAYER'],
      createdAt: '2026-11-01T10:00:00+08:00',
      wechatBound: true,
    };
    mocks.getUser.mockReturnValue(user);
    mocks.getPermissions.mockReturnValue([
      'ledger:view:any',
      'content:view:any',
      'dashboard:view:any',
      'fixedgroup:view:any',
    ]);
    mocks.fetchHomeMenus.mockResolvedValue({
      activities: false,
      ledger: true,
      posts: false,
      sponsors: true,
      votes: false,
      dashboard: true,
      leaderboards: true,
      cooperation: true,
      fixedGroups: false,
      groupingRules: true,
    });

    const page = pageInstance();
    await page.bootstrap();
    expect(page.data.quickEntries).toEqual([
      { icon: '💰', title: '账本', url: '/pages/ledger/index' },
      { icon: '🤝', title: '赞助', url: '/pages/sponsor/index' },
      { icon: '📊', title: '看板', url: '/packageDashboard/pages/dashboard/index' },
      { icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' },
      { icon: '🔗', title: '相互配合', url: '/packageDashboard/pages/cooperation/index' },
      { icon: '📋', title: '分组规则', url: '/pages/grouping-rules/index' },
    ]);

    mocks.fetchHomeMenus.mockResolvedValue({
      activities: false,
      ledger: false,
      posts: false,
      sponsors: false,
      votes: false,
      dashboard: false,
      leaderboards: false,
      cooperation: false,
      fixedGroups: false,
      groupingRules: false,
    });
    const hiddenAll = pageInstance();
    await hiddenAll.bootstrap();
    expect(hiddenAll.data.quickEntries).toEqual([]);
  });
});

/** 公告条当前展示的消息：由列表与轮播下标派生。 */
function visibleNotice(page: HomePage): MessagePublic | null {
  return page.data.noticeMessages[page.data.noticeIndex] ?? null;
}

describe('MP06 公共消息公告条', () => {
  it('未登录不请求、不展示', async () => {
    const page = pageInstance();
    await page.bootstrap();

    expect(mocks.listHomeMessages).not.toHaveBeenCalled();
    expect(visibleNotice(page)).toBeNull();
  });

  it('登录后展示第一条并按 5 秒轮播顺序切换', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({
      items: [
        { id: 11, title: '公告 A', content: '内容 A', publishedAt: null },
        { id: 12, title: '公告 B', content: '内容 B', publishedAt: null },
      ],
    });

    const page = pageInstance();
    await page.bootstrap();
    expect(visibleNotice(page)?.content).toBe('内容 A');

    page.rotateNotice();
    expect(visibleNotice(page)?.content).toBe('内容 B');
    page.rotateNotice();
    expect(visibleNotice(page)?.content).toBe('内容 A');
  });

  it('待审核与外挂登录后同样可见', async () => {
    for (const user of [
      { id: 2, status: 0, roles: ['GUEST'] },
      { id: 3, status: 1, roles: ['GUEST'] },
    ]) {
      mocks.getUser.mockReturnValue(user);
      mocks.listHomeMessages.mockResolvedValue({
        items: [{ id: 21, title: '队内公告', content: '内容', publishedAt: null }],
      });
      const page = pageInstance();
      await page.bootstrap();
      expect(visibleNotice(page)?.title).toBe('队内公告');
      expect(visibleNotice(page)?.content).toBe('内容');
    }
  });

  it('关闭后本次进入隐藏，再次进入首页重新展示', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({
      items: [{ id: 11, title: '公告 A', content: '内容 A', publishedAt: null }],
    });

    const page = pageInstance();
    await page.bootstrap();
    page.closeNotice();
    expect(visibleNotice(page)).toBeNull();

    // 再次进入首页（onShow 会重新 bootstrap）。
    await page.bootstrap();
    expect(visibleNotice(page)?.content).toBe('内容 A');
    expect(mocks.listHomeMessages).toHaveBeenCalledTimes(2);
  });

  it('无已发布消息时隐藏', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockResolvedValue({ items: [] });

    const page = pageInstance();
    await page.bootstrap();

    expect(page.data.noticeMessages).toEqual([]);
    expect(visibleNotice(page)).toBeNull();
  });

  it('加载失败静默，不影响首页', async () => {
    mocks.getUser.mockReturnValue({ id: 1, status: 1, roles: ['PLAYER'] });
    mocks.listHomeMessages.mockRejectedValue(new Error('network'));

    const page = pageInstance();
    await page.bootstrap();

    expect(visibleNotice(page)).toBeNull();
    expect(page.data.quickEntries.length).toBeGreaterThan(0);
  });
});

describe('MP06 首页 Hero 结构', () => {
  const wxml = readFileSync(
    fileURLToPath(new URL('../miniprogram/pages/home/index.wxml', import.meta.url)),
    'utf8',
  );

  const CREST_MAX_BYTES = 100 * 1024;

  it('队徽为 Hero 文案区最右侧子节点，动作区仅在有后台权限时渲染且仅保留管理后台', () => {
    expect(wxml).toMatch(
      /<image\s+class="hero__crest"[^>]*src="\/assets\/crest\.png"[^>]*\/>\s*<\/view>\s*(?=<view\s+class="hero-card")/,
    );
    expect(wxml).not.toMatch(/>\s*查看比赛\s*</);
    expect(wxml).not.toMatch(/>\s*球队名单\s*</);
    const actionsTag = wxml.match(/<view\b[^>]*class="hero__actions"[^>]*>/)?.[0] ?? '';
    expect(actionsTag).toContain('wx:if="{{canEnterAdmin}}"');
    const copyMain = wxml.slice(
      wxml.indexOf('class="hero__copy-main"'),
      wxml.indexOf('class="hero__crest"'),
    );
    expect(copyMain.match(/\sclass="btn\b/g)).toHaveLength(1);
    expect(copyMain).toContain('管理后台');
  });

  it('队徽资源存在且不超过 100KB 预算', () => {
    const asset = fileURLToPath(new URL('../miniprogram/assets/crest.png', import.meta.url));
    expect(existsSync(asset)).toBe(true);
    expect(statSync(asset).size).toBeLessThanOrEqual(CREST_MAX_BYTES);
  });

  it('快捷入口区块沿用最近比赛/最近动态标题样式，入口为空时整块隐藏', () => {
    expect(wxml).toMatch(
      /<view\b[^>]*wx:if="\{\{quickEntries\.length > 0\}\}"[^>]*class="section"[^>]*>\s*<view\b[^>]*class="section-head"[^>]*>\s*<text\b[^>]*class="section-head__title"[^>]*>更多<\/text>/,
    );
  });

  it('最近动态为简洁单列表：复用 post-card 模板，紧凑样式为 2 行摘要、小头像、封面与单行相册名', () => {
    const start = wxml.indexOf('class="section home-posts"');
    const end = wxml.indexOf('quickEntries.length > 0');
    expect(start).toBeGreaterThan(-1);
    expect(end).toBeGreaterThan(start);
    const section = wxml.slice(start, end);
    expect(section).toContain('class="home-post-list"');
    expect(section).toContain('bindtap="goPost"');
    expect(section).toContain('hover-class="home-post--pressed"');
    expect(section).toMatch(/<template\s+is="post-card"[^>]*compact/);
    const template = readFileSync(
      fileURLToPath(new URL('../miniprogram/templates/post-card.wxml', import.meta.url)),
      'utf8',
    );
    expect(template).toContain("compact ? '相册'");
    expect(template).toMatch(/<text\s+wx:if="\{\{!compact\}\}"[^>]*post__album-meta[^>]*>[\s\S]*?photoCountText/);
    const wxss = readFileSync(
      fileURLToPath(new URL('../miniprogram/pages/home/index.wxss', import.meta.url)),
      'utf8',
    );
    expect(wxss).toMatch(/\.home-post-list\s*\{[^}]*flex-direction:\s*column[^}]*gap:\s*20rpx/);
    expect(section).toContain('class="card home-post"');
    expect(wxss).toMatch(/\.home-post\s*\{[^}]*margin-bottom:\s*0/);
    expect(wxss).toMatch(
      /\.home-posts \.post__meta\s*\{[^}]*justify-content:\s*space-between/,
    );
    expect(wxss).toMatch(/\.home-post--pressed\s*\{[^}]*background:/);
    expect(wxss).toMatch(/\.home-posts \.post__avatar\s*\{[^}]*width:\s*56rpx/);
    expect(wxss).toMatch(/\.home-posts \.post__text\s*\{[^}]*-webkit-line-clamp:\s*2/);
    expect(wxss).toMatch(/\.home-posts \.post__cover\s*\{[^}]*width:\s*80rpx[^}]*height:\s*60rpx/);
    expect(wxss).toMatch(
      /\.home-posts \.post__album-title\s*\{[^}]*text-overflow:\s*ellipsis[^}]*white-space:\s*nowrap/,
    );
  });
});
