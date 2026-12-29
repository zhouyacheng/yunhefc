import type { AuthUser, PlayerView } from '../../types/api';
import {
  listMyRegistrations,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
} from '../../utils/api-client';
import { openPrivacy, openTerms } from '../../utils/agreement';
import { errorMessage } from '../../utils/api-errors';
import { cancel, confirmCancel } from '../../utils/registration-writes';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { clearUnreadBadge, refreshUnreadBadge } from '../../utils/notifications';
import { currentAppVersion } from '../../utils/version';
import { createPagedFeed, emptyPagedFeedState, type PagedFeed } from '../../utils/paged-feed';
import { invalidate, subscribe } from '../../utils/invalidation';
import { flushWebviewPreload, scheduleWebviewPreload } from '../../utils/webview-preload';
import {
  decorateNotification,
  decorateRegistration,
  identityOf,
  type IdentityView,
  type NotificationRow,
  type RegistrationRowView,
} from '../../utils/profile-view';
import {
  getPlayer,
  getUser,
  logout as logoutSession,
  restoreIfAgreed,
} from '../../utils/session';

const PAGE_SIZE = 10;

/** 首页/详情改动报名后失效此资源，本页在 onShow 重载报名列表。 */
const myRegistrations = subscribe('my-registrations');

let notificationFeed: PagedFeed<NotificationRow> | null = null;
let registrationFeed: PagedFeed<RegistrationRowView> | null = null;

function loggedOutState() {
  return {
    user: null,
    player: null,
    identity: null,
    pending: false,
    unreadCount: null,
    actionError: '',
    actionMessage: '',
  };
}

Page({
  data: {
    loading: true,
    user: null as AuthUser | null,
    player: null as PlayerView | null,
    identity: null as IdentityView | null,
    pending: false,
    notifications: emptyPagedFeedState<NotificationRow>('all'),
    registrations: emptyPagedFeedState<RegistrationRowView>('active'),
    markingAll: false,
    unreadCount: null as number | null,
    busyId: 0,
    cancelBusyId: 0,
    actionError: '',
    actionMessage: '',
    appVersion: currentAppVersion(),
  },

  /** 两个 feed 的释放登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad() {
    // toast 去重由 paged-feed 内聚;feed 的释放由 guardedLoads manage/dispose 统一保证。
    notificationFeed = createPagedFeed<NotificationRow>({
      pageSize: PAGE_SIZE,
      initialKey: 'all',
      fetchPage: async ({ key, page, pageSize }) => {
        const result = await listNotifications({ page, pageSize, unread: key === 'unread' });
        return { ...result, items: result.items.map(decorateNotification) };
      },
      onChange: (state) => this.setData({ notifications: state }),
    });
    this.guardedLoads().manage(notificationFeed);

    registrationFeed = createPagedFeed<RegistrationRowView>({
      pageSize: PAGE_SIZE,
      initialKey: 'active',
      fetchPage: async ({ key, page, pageSize }) => {
        const scope = key === 'history' ? 'history' : 'active';
        const result = await listMyRegistrations({ scope, page, pageSize });
        return { ...result, items: result.items.map(decorateRegistration) };
      },
      onChange: (state) => this.setData({ registrations: state }),
    });
    this.guardedLoads().manage(registrationFeed);
  },

  onShow() {
    scheduleWebviewPreload();
    void this.bootstrap();
  },

  onHide() {
    flushWebviewPreload();
  },

  onPullDownRefresh() {
    void this.bootstrap(true).then(() => wx.stopPullDownRefresh());
  },

  onUnload() {
    // 此前只置空未 dispose,在途分页响应会继续 setData(约定失守实例);现由 dispose 统一释放。
    this.guardedLoads().dispose();
    notificationFeed = null;
    registrationFeed = null;
  },

  async bootstrap(force = false) {
    if (!this.data.identity) {
      this.setData({ loading: true });
    }
    const previousUserId = this.data.user?.id ?? null;
    const user = await restoreIfAgreed();
    if (!user) {
      notificationFeed?.reset();
      registrationFeed?.reset();
      clearUnreadBadge();
      this.setData({ loading: false, ...loggedOutState() });
      return;
    }

    const player = getPlayer();
    const pending = user.status === 0;
    const switchedUser = previousUserId !== user.id;
    if (switchedUser) {
      notificationFeed?.reset();
      registrationFeed?.reset();
    }
    if (pending) {
      registrationFeed?.reset();
    }
    this.setData({
      loading: false,
      user,
      player,
      identity: identityOf(user, player),
      pending,
      actionError: '',
    });
    void refreshUnreadBadge().then((unreadCount) => {
      if (unreadCount !== null) {
        this.setData({ unreadCount });
      }
    });

    // 已加载过的列表保留分页位置；下拉刷新、切换账号、其他页面改动报名或首次进入时才重载。
    const forceRegistrations = myRegistrations.consume();
    const shouldLoadNotifications = force || switchedUser || !this.data.notifications.loaded;
    const shouldLoadRegistrations =
      !pending && (force || switchedUser || forceRegistrations || !this.data.registrations.loaded);
    await Promise.all([
      shouldLoadNotifications ? (notificationFeed?.load() ?? Promise.resolve()) : Promise.resolve(),
      shouldLoadRegistrations ? (registrationFeed?.load() ?? Promise.resolve()) : Promise.resolve(),
    ]);
  },

  switchNotificationFilter(event: WechatMiniprogram.BaseEvent) {
    notificationFeed?.setKey(String(event.currentTarget.dataset.filter ?? ''));
  },

  loadMoreNotifications() {
    void notificationFeed?.loadMore();
  },

  retryNotifications() {
    void notificationFeed?.load();
  },

  async openNotification(event: WechatMiniprogram.BaseEvent) {
    const id = Number(event.currentTarget.dataset.id);
    const item = this.data.notifications.items.find((row) => row.id === id);
    if (!item || this.data.busyId) {
      return;
    }
    this.setData({ busyId: id, actionError: '' });
    try {
      if (item.unread) {
        try {
          await markNotificationRead(id);
          const unreadCount = await refreshUnreadBadge();
          if (unreadCount !== null) {
            this.setData({ unreadCount });
          }
        } catch (error) {
          // 已读失败不阻断 MATCH 跳转。
          this.setData({ actionError: errorMessage(error, '标记已读失败，请稍后重试') });
        }
        await notificationFeed?.load();
      }
      if (item.invalidate) {
        invalidate(item.invalidate);
      }
      if (item.linkUrl) {
        await wx.navigateTo({ url: item.linkUrl });
      }
    } finally {
      this.setData({ busyId: 0 });
    }
  },

  async markAllRead() {
    if (this.data.markingAll || this.data.unreadCount === 0) {
      return;
    }
    this.setData({ markingAll: true, actionError: '', actionMessage: '' });
    try {
      await markAllNotificationsRead();
      await notificationFeed?.load();
      this.setData({ actionMessage: '已全部标记为已读', unreadCount: 0 });
      void refreshUnreadBadge();
    } catch (error) {
      this.setData({ actionError: errorMessage(error, '全部已读失败，请稍后重试') });
    } finally {
      this.setData({ markingAll: false });
    }
  },

  switchRegistrationScope(event: WechatMiniprogram.BaseEvent) {
    registrationFeed?.setKey(String(event.currentTarget.dataset.scope ?? ''));
  },

  loadMoreRegistrations() {
    void registrationFeed?.loadMore();
  },

  retryRegistrations() {
    void registrationFeed?.load();
  },

  goMatch(event: WechatMiniprogram.BaseEvent) {
    const id = Number(event.currentTarget.dataset.id);
    // 详情页可能取消报名；返回时强制重载进行中/历史列表。
    invalidate('my-registrations');
    void wx.navigateTo({ url: `/pages/match-detail/index?id=${id}` });
  },

  async cancelRegistration(event: WechatMiniprogram.BaseEvent) {
    const matchId = Number(event.currentTarget.dataset.id);
    if (!matchId || this.data.cancelBusyId) {
      return;
    }
    const row = (this.data.registrations.items as RegistrationRowView[]).find(
      (item) => item.matchId === matchId,
    );
    if (!row) {
      return;
    }
    // 不重取详情：canCancel 作入口门禁，时间窗漂移由服务端 REG-02 校验与冲突重载兜底。
    // cancelledStatus 取行快照；加载后候补才递补为正式时，成功弹窗文案可能停在「已取消候补」。
    if (!row.canCancel) {
      wx.showToast({ title: '当前不可取消', icon: 'none' });
      return;
    }
    if (!(await confirmCancel(row.cancelLabel))) {
      return;
    }
    this.setData({ cancelBusyId: matchId });
    try {
      const outcome = await cancel({ matchId, cancelledStatus: row.registrationStatus });
      if (outcome.ok) {
        wx.showModal({
          title: '已取消',
          content: outcome.patch.actionMessage ?? '',
          showCancel: false,
        });
        await registrationFeed?.load();
      } else {
        wx.showToast({ title: outcome.error, icon: 'none' });
        if (outcome.reload) {
          await registrationFeed?.load();
        }
      }
    } finally {
      this.setData({ cancelBusyId: 0 });
    }
  },

  goLogin() {
    void wx.navigateTo({ url: '/pages/login/index' });
  },

  goTerms() {
    openTerms();
  },

  goPrivacy() {
    openPrivacy();
  },

  onAvatarError() {
    this.setData({ 'identity.avatarUrl': '' });
  },

  goEdit() {
    if (this.data.pending) {
      wx.showToast({ title: '账号待审核，暂不能编辑资料', icon: 'none' });
      return;
    }
    void wx.navigateTo({ url: '/pages/profile-edit/index' });
  },

  confirmLogout() {
    wx.showModal({
      title: '退出登录',
      content: '确定退出当前账号吗？',
      confirmText: '退出',
      confirmColor: '#dc2626',
      success: (res) => {
        if (res.confirm) {
          void this.performLogout();
        }
      },
    });
  },

  async performLogout() {
    try {
      await logoutSession();
      notificationFeed?.reset();
      registrationFeed?.reset();
      clearUnreadBadge();
      this.setData(loggedOutState());
      wx.showToast({ title: '已退出登录', icon: 'none' });
    } catch (error) {
      if (!getUser()) {
        notificationFeed?.reset();
        registrationFeed?.reset();
        clearUnreadBadge();
        this.setData(loggedOutState());
        return;
      }
      wx.showToast({
        title: errorMessage(error, '退出失败，请稍后重试'),
        icon: 'none',
      });
    }
  },
});
