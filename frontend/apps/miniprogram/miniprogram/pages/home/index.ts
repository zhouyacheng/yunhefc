import type { MatchDetail, MatchSummary, MessagePublic } from '../../types/api';
import { adminEntryUrl } from '../../utils/admin-entry';
import {
  fetchHomeMenus,
  fetchMatchDetail,
  issueAdminTicket,
  listHomeMessages,
  listPosts,
  listRecentMatches,
} from '../../utils/api-client';
import {
  buildContentPostRow,
  clearPostAvatar,
  contentVisible,
  HOME_RECENT_POST_FETCH_PAGE_SIZE,
  HOME_RECENT_POST_LIMIT,
  markCoverBroken,
  type ContentPostRow,
} from '../../utils/content';
import { dashboardVisible } from '../../utils/dashboard';
import { fixedGroupVisible } from '../../utils/fixedgroup';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { buildHero, type HeroView } from '../../utils/home-view';
import { buildMatchCard, type MatchCardView } from '../../utils/match-view';
import {
  hasBackendPermission,
  hasPermission,
  isPending,
  LEDGER_VIEW_ANY,
} from '../../utils/permissions';
import { signup } from '../../utils/registration-writes';
import { getPermissions, getPlayer, getUser, sessionReady } from '../../utils/session';
import { enableShareMenu, staticPageShare } from '../../utils/share';
import { PAGE_PATHS } from '../../utils/routes';

let heroDetail: MatchDetail | null = null;
let hasLoaded = false;

function heroView(detail: MatchDetail, now: number): HeroView {
  return buildHero(detail, getUser(), getPlayer(), getPermissions(), now);
}

interface QuickEntryView {
  icon: string;
  title: string;
  url: string;
}

Page({
  ...staticPageShare('云河FC', PAGE_PATHS.home),

  data: {
    loading: true,
    error: '',
    hero: null as HeroView | null,
    recent: [] as MatchCardView[],
    showPosts: false,
    recentPosts: [] as ContentPostRow[],
    coverBroken: {} as Record<string, true>,
    signupBusy: false,
    canEnterAdmin: false,
    quickEntries: [] as QuickEntryView[],
    adminBusy: false,
    noticeMessages: [] as MessagePublic[],
    noticeIndex: 0,
    noticeClosed: false,
  },

  /** 主加载 + 30 秒 CTA 周期共用的代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,
  /** 最近动态请求代次：避免慢响应覆盖新结果。 */
  postsSeq: 0,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad() {
    enableShareMenu();
    // CTA 截止随时间漂移：30 秒同步一次，由 show/hide/dispose 统一管生命周期。
    this.guardedLoads().every(30_000, () => this.syncCta());
    // 公共消息公告条：多条每 5 秒轮播；单条或空态由 rotateNotice 自行跳过。
    this.guardedLoads().every(5_000, () => this.rotateNotice());
  },

  onShow() {
    void this.bootstrap();
    this.guardedLoads().show();
  },

  onHide() {
    this.guardedLoads().hide();
  },

  onUnload() {
    this.guardedLoads().dispose();
    heroDetail = null;
    hasLoaded = false;
  },

  onPullDownRefresh() {
    // 静默刷新：失败保留已有内容并 toast，仅首次加载无内容时展示整页错误。
    void Promise.all([this.load(true), this.loadPosts(this.data.showPosts)]).then(() =>
      wx.stopPullDownRefresh(),
    );
  },

  async bootstrap() {
    // 每次进入首页重新展示公告：关闭仅对本次进入有效（onShow 每次都会走到这里）。
    this.setData({ noticeClosed: false });
    // 等启动静默登录结束再加载，保证 myRegistration 与 CTA 使用当前身份。
    await sessionReady();
    const permissions = getPermissions();
    // 首页入口依次为活动 → 账本（条件）→ 赞助（公开常驻）→ 看板（条件）→ 排行榜 → 相互配合 → 固定小组（条件）→ 分组规则。
    // P-206/P-212：首页不提供投票入口；投票页面路由已取消注册，VOTE 通知保留文案但不再带落点。
    // 账本与 Web C01 同口径，仅具备 ledger:view:any 且非待审核的账号可见。
    // 动态不再作为入口：可查看内容的账号在「最近比赛」下方直接看到最近 3 条动态（受首页功能菜单「动态」开关控制）。
    const user = getUser();
    const menusPromise = fetchHomeMenus();
    const matchesPromise = this.load(true);
    const menus = await menusPromise;
    const quickEntries: QuickEntryView[] = [];
    if (menus.activities) {
      quickEntries.push({ icon: '🎉', title: '活动', url: '/pages/activity/index' });
    }
    if (
      menus.ledger &&
      !isPending(user?.status ?? 1) &&
      hasPermission(permissions, LEDGER_VIEW_ANY)
    ) {
      quickEntries.push({ icon: '💰', title: '账本', url: '/pages/ledger/index' });
    }
    if (menus.sponsors) {
      quickEntries.push({ icon: '🤝', title: '赞助', url: '/pages/sponsor/index' });
    }
    if (menus.dashboard && dashboardVisible(user, permissions)) {
      quickEntries.push({
        icon: '📊',
        title: '看板',
        url: '/packageDashboard/pages/dashboard/index',
      });
    }
    if (menus.leaderboards) {
      quickEntries.push({ icon: '🏅', title: '排行榜', url: '/pages/leaderboard/index' });
    }
    if (menus.cooperation) {
      quickEntries.push({
        icon: '🔗',
        title: '相互配合',
        url: '/packageDashboard/pages/cooperation/index',
      });
    }
    if (menus.fixedGroups && fixedGroupVisible(user, permissions)) {
      quickEntries.push({ icon: '👥', title: '固定小组', url: '/pages/fixed-groups/index' });
    }
    if (menus.groupingRules) {
      quickEntries.push({
        icon: '📋',
        title: '分组规则',
        url: PAGE_PATHS.groupingRules,
      });
    }
    const showPosts = menus.posts && contentVisible(user, permissions);
    this.setData({
      canEnterAdmin: hasBackendPermission(permissions, user?.roles),
      quickEntries,
      showPosts,
    });
    if (user) {
      await this.loadNotice();
    } else {
      this.setData({ noticeMessages: [], noticeIndex: 0 });
    }
    await Promise.all([matchesPromise, this.loadPosts(showPosts)]);
  },

  async load(silent: boolean) {
    await this.guardedLoads().run({
      key: '',
      errorText: '加载失败，请稍后重试',
      // 静默刷新保留旧内容,不把整页打回 loading 骨架。
      begin: () => (silent ? { loading: this.data.loading, error: this.data.error } : {}),
      fetch: async () => {
        const page = await listRecentMatches();
        const [first] = page.items;
        const recent = page.items.filter((match) => match.id !== first?.id).slice(0, 3);
        if (!first) {
          return { hero: null as MatchDetail | null, recent: [] as MatchSummary[] };
        }
        const detail = await fetchMatchDetail(first.id);
        return { hero: detail, recent };
      },
      map: (result) => {
        heroDetail = result.hero;
        hasLoaded = true;
        const now = Date.now();
        return {
          hero: result.hero ? heroView(result.hero, now) : null,
          recent: result.recent.map(buildMatchCard),
          error: '',
        };
      },
      fail: (_error, message) => {
        if (silent && hasLoaded) {
          wx.showToast({ title: message, icon: 'none' });
          return {};
        }
        heroDetail = null;
        return { error: message, hero: null, recent: [] };
      },
    });
  },

  syncCta() {
    if (!heroDetail) {
      return;
    }
    this.setData({ hero: heroView(heroDetail, Date.now()) });
  },

  /** 最近动态：仅取第一页前 3 条；未授权、开关关闭或失败时静默隐藏，不影响首页其余内容。 */
  async loadPosts(show: boolean) {
    const seq = ++this.postsSeq;
    if (!show) {
      this.setData({ recentPosts: [] });
      return;
    }
    try {
      const result = await listPosts({ page: 1, pageSize: HOME_RECENT_POST_FETCH_PAGE_SIZE });
      if (seq !== this.postsSeq) {
        return;
      }
      const viewer = { userId: getUser()?.id ?? null, canDeleteAny: false };
      this.setData({
        recentPosts: result.items
          .slice(0, HOME_RECENT_POST_LIMIT)
          .map((post) => buildContentPostRow(post, viewer)),
      });
    } catch {
      if (seq === this.postsSeq) {
        this.setData({ recentPosts: [] });
      }
    }
  },

  onAvatarError(event: WechatMiniprogram.CustomEvent) {
    const id = Number(event.currentTarget.dataset.id);
    if (!this.data.recentPosts.some((item) => item.id === id)) {
      return;
    }
    this.setData({ recentPosts: clearPostAvatar(this.data.recentPosts, id) });
  },

  onCoverError(event: WechatMiniprogram.CustomEvent) {
    const url = String(event.currentTarget.dataset.url ?? '');
    if (!url) {
      return;
    }
    this.setData({ coverBroken: markCoverBroken(this.data.coverBroken, url) });
  },

  /** 首页整卡进入动态详情并定位；模板点击相册块阻止冒泡后也落到同一目标。 */
  onAlbumBlockTap(event: WechatMiniprogram.BaseEvent) {
    const postId = Number(event.currentTarget.dataset.postId);
    if (postId) {
      this.goPostById(postId);
    }
  },

  async loadNotice() {
    if (this.data.noticeClosed) {
      return;
    }
    try {
      const { items } = await listHomeMessages();
      const messages = items ?? [];
      this.setData({
        noticeMessages: messages,
        noticeIndex: 0,
      });
    } catch {
      // 公告条失败静默，不影响首页比赛内容。
    }
  },

  rotateNotice() {
    const messages = this.data.noticeMessages;
    if (messages.length <= 1) {
      return;
    }
    const index = (this.data.noticeIndex + 1) % messages.length;
    this.setData({ noticeIndex: index });
  },

  /** 关闭公告条：仅本次进入隐藏，不落本地。 */
  closeNotice() {
    this.setData({ noticeClosed: true, noticeMessages: [], noticeIndex: 0 });
  },

  retry() {
    void this.load(false);
  },

  async onCtaTap() {
    const hero = this.data.hero;
    if (!hero || hero.cta.disabled || this.data.signupBusy) {
      return;
    }
    if (hero.cta.action === 'login') {
      void wx.navigateTo({ url: '/pages/login/index' });
      return;
    }
    if (hero.cta.action === 'view-detail') {
      void wx.navigateTo({ url: `/pages/match-detail/index?id=${hero.id}` });
      return;
    }
    if (hero.cta.action !== 'register') {
      return;
    }
    this.setData({ signupBusy: true });
    try {
      const outcome = await signup(hero.id);
      wx.showToast({ title: outcome.ok ? outcome.toast : outcome.error, icon: 'none' });
      if (outcome.ok || outcome.reload) {
        await this.load(true);
      }
    } finally {
      this.setData({ signupBusy: false });
    }
  },

  /** 与 C 端一致：先签一次性票据；个人主体不支持 web-view，复制链接由浏览器打开。 */
  async onAdminTap() {
    if (!this.data.canEnterAdmin || this.data.adminBusy) {
      return;
    }
    this.setData({ adminBusy: true });
    let url = adminEntryUrl(null);
    let hint = '请在浏览器打开，并用手机号 + 密码登录后台。';
    try {
      const { ticket } = await issueAdminTicket();
      url = adminEntryUrl(ticket);
      hint = '链接 60 秒内有效，请在浏览器打开自动登录。';
    } catch {
      // 票据签发失败回退 B 端登录页，由后台自行登录（与 C 端一致）。
    }
    wx.setClipboardData({
      data: url,
      success: () => {
        wx.showModal({
          title: '管理后台',
          content: `链接已复制，${hint}`,
          showCancel: false,
          confirmText: '知道了',
        });
      },
      fail: () => {
        wx.showModal({
          title: '管理后台',
          content: `复制失败，请手动访问：${url}`,
          showCancel: false,
        });
      },
      complete: () => this.setData({ adminBusy: false }),
    });
  },

  goDetail(event: WechatMiniprogram.BaseEvent) {
    const id = event.currentTarget.dataset.id as number;
    void wx.navigateTo({ url: `/pages/match-detail/index?id=${id}` });
  },

  goSchedule() {
    void wx.switchTab({ url: '/pages/schedule/index' });
  },

  goQuickEntry(event: WechatMiniprogram.BaseEvent) {
    const url = event.currentTarget.dataset.url as string;
    void wx.navigateTo({ url });
  },

  goPosts() {
    void wx.navigateTo({ url: '/pages/posts/index' });
  },

  goPost(event: WechatMiniprogram.BaseEvent) {
    this.goPostById(Number(event.currentTarget.dataset.id));
  },

  goPostById(id: number) {
    void wx.navigateTo({ url: `/pages/posts/index?post=${id}` });
  },
});
