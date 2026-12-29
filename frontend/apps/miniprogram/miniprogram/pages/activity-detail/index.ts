import type {
  ActivityDetail,
  ActivitySignup,
  ActivityStatus,
  Page,
} from '../../types/api';
import {
  cancelActivitySignup,
  changeActivityStatus,
  createActivityInvite,
  fetchActivity,
  listActivitySignups,
  recordActivityShare,
  signupActivity,
} from '../../utils/api-client';
import { activityStatusOptions, type ActivityStatusOption } from '../../utils/activity-status';
import { ACCOUNT_STATUS_PENDING, isActiveAccount } from '../../utils/account-status';
import {
  ACTIVITY_SHARE_COVER_FALLBACK,
  ACTIVITY_TIMELINE_COVER,
  buildActivityShareCoverData,
  renderActivityShareCover,
} from '../../utils/activity-share-cover';
import { errorMessage, shouldRefreshAfterActivityConflict } from '../../utils/api-errors';
import { contentVisible } from '../../utils/content';
import { openRelatedAlbum } from '../../utils/content-entry';
import {
  activityAction,
  activityCanCancel,
  activityCapacityPercent,
  activityCostText,
  activityCountText,
  activitySignupCardText,
  activityStatusText,
  activityStatusTone,
  activityTimeText,
  activityTypeText,
  clampGalleryIndex,
  familySummary,
  withoutFailedImage,
  type ActivityActionView,
  type ActivityStatusTone,
} from '../../utils/activity-view';
import { formatDayStartTime } from '../../utils/datetime';
import { inviteLandingPath } from '../../utils/invite';
import {
  closeInviteSheet,
  initialInviteShareData,
  openInviteSheet,
  submitInviteSheet,
} from '../../utils/invite-share';
import {
  createGuardedLoads,
  refreshGuard,
  type GuardedLoads,
} from '../../utils/guarded-load';
import { invalidate } from '../../utils/invalidation';
import {
  ACTIVITY_MANAGE_ANY,
  ACTIVITY_SIGNUP_OWN,
  ACTIVITY_VIEW_ANY,
  hasPermission,
} from '../../utils/permissions';
import { getPermissions, getPlayer, getUser, sessionReady } from '../../utils/session';
import { SHARE_COVER_HEIGHT, SHARE_COVER_WIDTH, generateShareCover } from '../../utils/share-cover';
import {
  activityShareCoverUrl,
  enableShareMenu,
  encodeShareQuery,
  shareToFriend,
  shareToTimeline,
  type ShareCoverRatio,
} from '../../utils/share';
import { isShareSinglePage } from '../../utils/single-page';

/** 报名队列行：在 ACT-05 返回字段上补展示文案。 */
interface ActivitySignupRowView extends ActivitySignup {
  initial: string;
  familyText: string;
  isMine: boolean;
}

const RESTRICTED_SIGNUP_HINT = '仅正式球员可报名';
const SIGNUP_PAGE_SIZE = 100;

function confirmDialog(title: string, content: string): Promise<boolean> {
  return new Promise<boolean>((resolve) => {
    wx.showModal({
      title,
      content,
      success: (result) => resolve(result.confirm),
      fail: () => resolve(false),
    });
  });
}

Page({
  /** 是否已成功加载过详情；静默刷新失败时据此保留旧内容。 */
  hasLoaded: false,

  data: {
    id: 0,
    loading: true,
    error: '',
    activity: null as ActivityDetail | null,
    typeText: '',
    statusText: '',
    statusTone: 'closed' as ActivityStatusTone,
    action: null as ActivityActionView | null,
    timeText: '',
    deadlineText: '',
    costText: '',
    countText: '',
    signupCardText: '',
    capacityPercent: 0,
    galleryIndex: 0,
    mySignup: null as ActivitySignup | null,
    registered: false,
    canCancel: false,
    authenticated: false,
    pending: false,
    canSignupPerm: false,
    hint: '',
    signupBusy: false,
    cancelBusy: false,
    actionError: '',
    sheetOpen: false,
    withFamily: false,
    familyNote: '',
    canChangeStatus: false,
    canViewContent: false,
    photoBusy: false,
    statusOpen: false,
    statusOptions: [] as ActivityStatusOption[],
    statusBusy: false,
    statusError: '',
    canViewSignups: false,
    signups: [] as ActivitySignupRowView[],
    signupTotal: null as number | null,
    signupsLoading: false,
    signupsError: '',
    shareCoverPath: ACTIVITY_SHARE_COVER_FALLBACK,
    shareCoverReady: false,
    shareCoverStyle: `width:${SHARE_COVER_WIDTH}px;height:${SHARE_COVER_HEIGHT}px;`,
    singlePage: false,
    ...initialInviteShareData(),
  },

  /** 页面全部 loader（详情、报名队列、分享封面）共用的代次登记表；懒创建。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad(options: Record<string, string | undefined>) {
    enableShareMenu();
    const singlePage = isShareSinglePage();
    const id = Number(options.id);
    if (!id || id < 1) {
      this.setData({ loading: false, error: '活动不存在', singlePage });
      return;
    }
    this.setData({ id, singlePage });
    void this.load(false);
  },

  onShow() {
    // 从登录页返回后刷新登录态与 mySignup；首次 onShow 早于首次请求完成，不会重复加载。
    if (this.hasLoaded) {
      void this.load(this.hasLoaded);
    }
  },

  onUnload() {
    this.guardedLoads().dispose();
    this.loadRegistry = null;
    this.hasLoaded = false;
  },

  shareTitle(): string {
    const activity = this.data.activity;
    return activity ? `${activity.title} · 活动邀请` : '云河FC 活动';
  },

  shareImage(): string {
    return this.data.shareCoverReady
      ? this.data.shareCoverPath
      : ACTIVITY_SHARE_COVER_FALLBACK;
  },

  /** ACT-16 活动分享留痕：仅已登录 ACTIVE 用户上报，失败静默不影响分享（P-249）。 */
  reportShare() {
    const user = getUser();
    if (isShareSinglePage() || !isActiveAccount(user) || this.data.id < 1) {
      return;
    }
    void recordActivityShare(this.data.id).catch(() => undefined);
  },

  /** 「分享活动」按钮：未登录先登录；待审核不可创建邀请。 */
  openShare() {
    if (this.data.singlePage) {
      return;
    }
    if (!this.data.authenticated) {
      this.goLogin();
      return;
    }
    if (this.data.pending) {
      wx.showToast({ title: '账号待审核，暂不可分享活动', icon: 'none' });
      return;
    }
    openInviteSheet(this);
  },

  closeInvite() {
    closeInviteSheet(this);
  },

  /** INV-07 创建活动邀请；token 只返回一次，保存在页面内供微信分享使用。 */
  async submitInvite(event: WechatMiniprogram.CustomEvent) {
    await submitInviteSheet(
      this,
      event,
      (payload) => createActivityInvite(this.data.id, payload),
      '创建分享链接失败，请稍后重试',
    );
  },

  onShareAppMessage(
    options?: WechatMiniprogram.Page.IShareAppMessageOption,
  ): WechatMiniprogram.Page.ICustomShareContent {
    this.reportShare();
    // 页面内「分享活动」面板分享活动邀请卡片；右上角转发菜单分享活动详情页本身。
    if (options?.from === 'button') {
      return shareToFriend({
        title: this.shareTitle(),
        path: inviteLandingPath(this.data.inviteCreated?.token ?? ''),
        imageUrl: this.shareImage(),
      });
    }
    return shareToFriend({
      title: this.shareTitle(),
      path: `/pages/activity-detail/index?id=${this.data.id}`,
      imageUrl: this.shareImage(),
    });
  },

  /** 朋友圈封面由后端按当前活动信息生成（SHR-02）；无效或未加载返回 null 走静态兜底。 */
  shareCoverUrl(ratio: ShareCoverRatio): string | null {
    return this.data.activity && this.data.id > 0
      ? activityShareCoverUrl(this.data.id, ratio)
      : null;
  },

  onShareTimeline(): WechatMiniprogram.Page.ICustomTimelineContent {
    this.reportShare();
    // 朋友圈封面需 HTTPS 直链，不复用 canvas 临时路径。
    return shareToTimeline({
      title: this.shareTitle(),
      query: encodeShareQuery({ id: this.data.id || undefined }),
      imageUrl: this.shareCoverUrl('1x1') ?? ACTIVITY_TIMELINE_COVER,
    });
  },

  async load(silent: boolean) {
    const id = this.data.id;
    if (!id) {
      return;
    }
    await this.guardedLoads().run<ActivityDetail>({
      key: '',
      errorText: '加载失败，请稍后重试',
      // 静默刷新保留旧详情，不把整页打回骨架；失败时保留旧内容并 toast。
      ...refreshGuard({
        silent,
        loaded: this.hasLoaded,
        state: this.data,
        notify: (message) => wx.showToast({ title: message, icon: 'none' }),
        onReset: () => {
          this.hasLoaded = false;
        },
      }),
      // 等启动静默登录结束再取详情；被取代的运行在发请求前即中止（旧版 seq 检查等价）。
      ready: () => sessionReady(),
      fetch: () => fetchActivity(id),
      map: (activity) => {
        this.hasLoaded = true;
        return this.activityPatch(activity);
      },
      after: () => {
        void this.prepareShareCover();
        if (this.data.canViewSignups) {
          void this.loadSignups();
        }
      },
    });
  },

  /** 详情 → 展示字段补丁；登录态、权限与派生文案集中在此计算。 */
  activityPatch(activity: ActivityDetail): Record<string, unknown> {
    const now = Date.now();
    const user = getUser();
    const authenticated = !!user;
    const pending = user?.status === ACCOUNT_STATUS_PENDING;
    const mySignup = activity.mySignup && activity.mySignup.status === 0 ? activity.mySignup : null;
    const action = activityAction(activity, now);
    const canSignupPerm = authenticated && hasPermission(getPermissions(), ACTIVITY_SIGNUP_OWN);
    const canChangeStatus = authenticated && hasPermission(getPermissions(), ACTIVITY_MANAGE_ANY);
    const canViewContent = contentVisible(user, getPermissions());
    const canViewSignups = authenticated && hasPermission(getPermissions(), ACTIVITY_VIEW_ANY);
    const hint =
      action.reason || (authenticated && !pending && !canSignupPerm ? RESTRICTED_SIGNUP_HINT : '');
    return {
      activity,
      typeText: activityTypeText(activity.type),
      statusText: activityStatusText(activity.status),
      statusTone: activityStatusTone(activity.status),
      action,
      timeText: activityTimeText(activity),
      deadlineText: formatDayStartTime(activity.signupDeadline),
      costText: activityCostText(activity),
      countText: activityCountText(activity),
      signupCardText: activitySignupCardText(activity),
      capacityPercent: activityCapacityPercent(activity),
      galleryIndex: clampGalleryIndex(this.data.galleryIndex, activity.locationImageUrls.length),
      mySignup,
      registered: !!mySignup,
      canCancel: activityCanCancel(activity, now),
      authenticated,
      pending,
      canSignupPerm,
      canChangeStatus,
      canViewContent,
      canViewSignups,
      signups: canViewSignups ? this.data.signups : [],
      signupTotal: canViewSignups ? this.data.signupTotal : null,
      signupsLoading: canViewSignups ? this.data.signupsLoading : false,
      signupsError: canViewSignups ? this.data.signupsError : '',
      statusOptions: activityStatusOptions(activity.status),
      hint,
      loading: false,
      error: '',
      actionError: '',
    };
  },

  /** 按当前活动生成 5:4 分享封面；失败回退站点静态 HTTPS 品牌图，分享按钮随后恢复可用；代次守卫丢弃旧图。 */
  async prepareShareCover(): Promise<void> {
    const activity = this.data.activity;
    if (!activity) {
      return;
    }
    await this.guardedLoads().run<string>({
      key: 'cover',
      errorText: '分享封面生成失败',
      fetch: () =>
        generateShareCover(
          '#activity-share-cover',
          (canvas) => renderActivityShareCover(canvas, buildActivityShareCoverData(activity)),
          ACTIVITY_SHARE_COVER_FALLBACK,
        ),
      map: (path) => ({ shareCoverPath: path, shareCoverReady: true }),
    });
  },

  /** ACT-05 报名队列；详情接口不内联名单，登录且持 activity:view:any 时单独加载。 */
  async loadSignups() {
    if (!this.data.canViewSignups) {
      return;
    }
    await this.guardedLoads().run<Page<ActivitySignup>>({
      key: 'signups',
      errorText: '报名队列加载失败，请稍后重试',
      // 已有队列时静默重载，不闪队列骨架。
      begin: () => ({ signupsLoading: this.data.signups.length === 0 }),
      fetch: () =>
        listActivitySignups(this.data.id, {
          page: 1,
          pageSize: SIGNUP_PAGE_SIZE,
        }),
      map: (page) => {
        const myPlayerId = getPlayer()?.id ?? this.data.mySignup?.playerId ?? null;
        return {
          signups: page.items.map((item) => ({
            ...item,
            initial: item.playerName.slice(0, 1),
            familyText: item.withFamily ? familySummary(item) : '',
            isMine: myPlayerId !== null && item.playerId === myPlayerId,
          })),
          signupTotal: page.total,
        };
      },
    });
  },

  retrySignups() {
    void this.loadSignups();
  },

  goLogin() {
    void wx.navigateTo({ url: '/pages/login/index' });
  },

  openSignup() {
    const action = this.data.action;
    if (!action || action.disabled || this.data.signupBusy) {
      if (action?.reason) {
        wx.showToast({ title: action.reason, icon: 'none' });
      }
      return;
    }
    if (!this.data.canSignupPerm) {
      wx.showToast({ title: RESTRICTED_SIGNUP_HINT, icon: 'none' });
      return;
    }
    this.setData({
      sheetOpen: true,
      withFamily: false,
      familyNote: '',
      actionError: '',
    });
  },

  closeSheet() {
    if (this.data.signupBusy) {
      return;
    }
    this.setData({ sheetOpen: false });
  },

  onFamilyToggle(event: WechatMiniprogram.CustomEvent) {
    this.setData({ withFamily: Boolean(event.detail) });
  },

  onFamilyNoteChange(event: WechatMiniprogram.CustomEvent) {
    this.setData({ familyNote: String(event.detail || '') });
  },

  async submitSignup() {
    if (this.data.signupBusy) {
      return;
    }
    this.setData({ signupBusy: true, actionError: '' });
    try {
      const familyAllowed = this.data.activity?.familyAllowed === true;
      const withFamily = familyAllowed && this.data.withFamily;
      const familyNote = withFamily ? this.data.familyNote.trim() : '';
      await signupActivity(this.data.id, {
        withFamily,
        familyNote: familyNote || undefined,
      });
      invalidate('activities');
      this.setData({ sheetOpen: false });
      wx.showToast({ title: '报名成功', icon: 'none' });
      await this.load(true);
    } catch (error) {
      const message = errorMessage(error, '报名失败，请稍后重试');
      this.setData({ actionError: message });
      wx.showToast({ title: message, icon: 'none' });
      if (shouldRefreshAfterActivityConflict(error)) {
        this.setData({ sheetOpen: false });
        await this.load(true);
      }
    } finally {
      this.setData({ signupBusy: false });
    }
  },

  async cancelSignup() {
    if (this.data.cancelBusy || !this.data.mySignup) {
      return;
    }
    if (!this.data.canCancel) {
      wx.showToast({ title: '报名已截止，无法取消', icon: 'none' });
      return;
    }
    if (!(await confirmDialog('取消报名', '确认取消本次活动报名？'))) {
      return;
    }
    this.setData({ cancelBusy: true, actionError: '' });
    try {
      const result = await cancelActivitySignup(this.data.id);
      invalidate('activities');
      wx.showToast({ title: result.cancelled ? '已取消报名' : '报名已取消', icon: 'none' });
      await this.load(true);
    } catch (error) {
      const message = errorMessage(error, '取消报名失败，请稍后重试');
      this.setData({ actionError: message });
      wx.showToast({ title: message, icon: 'none' });
      if (shouldRefreshAfterActivityConflict(error)) {
        await this.load(true);
      }
    } finally {
      this.setData({ cancelBusy: false });
    }
  },

  /** MP11 头部「照片」：有相册按活动过滤进入 MP14，无相册自动建默认相册后进入详情。 */
  async openPhotos(): Promise<void> {
    const activity = this.data.activity;
    if (!activity || !this.data.canViewContent || this.data.photoBusy) {
      return;
    }
    this.setData({ photoBusy: true });
    try {
      await openRelatedAlbum({ activityId: activity.id, title: activity.title });
    } catch (error) {
      wx.showToast({
        title: errorMessage(error, '相册打开失败，请稍后重试'),
        icon: 'none',
      });
    } finally {
      this.setData({ photoBusy: false });
    }
  },

  openStatus() {
    if (!this.data.canChangeStatus) {
      return;
    }
    this.setData({
      statusOpen: true,
      statusError: '',
    });
  },

  closeStatus() {
    if (this.data.statusBusy) {
      return;
    }
    this.setData({ statusOpen: false });
  },

  onStatusChange(event: WechatMiniprogram.CustomEvent) {
    void this.submitStatus(Number(event.detail.status) as ActivityStatus);
  },

  onStatusCancel(event: WechatMiniprogram.CustomEvent) {
    void this.submitStatus(3, String(event.detail.reason));
  },

  async submitStatus(status: ActivityStatus, reason?: string) {
    const activity = this.data.activity;
    if (!activity || this.data.statusBusy) {
      return;
    }
    this.setData({ statusBusy: true, statusError: '' });
    try {
      await changeActivityStatus(activity.id, {
        status,
        version: activity.version,
        ...(reason ? { reason } : {}),
      });
      invalidate('activities');
      this.setData({ statusOpen: false });
      wx.showToast({
        title: `状态已改为${activityStatusText(status)}`,
        icon: 'none',
      });
      await this.load(true);
    } catch (error) {
      const message = errorMessage(error, '状态修改失败，请稍后重试');
      this.setData({ statusError: message });
      if (shouldRefreshAfterActivityConflict(error)) {
        await this.load(true);
      }
    } finally {
      this.setData({ statusBusy: false });
    }
  },

  retry() {
    this.hasLoaded = false;
    void this.load(false);
  },

  onImageError(event: WechatMiniprogram.CustomEvent) {
    const index = Number(event.currentTarget.dataset.index);
    const urls = this.data.activity?.locationImageUrls ?? [];
    const next = withoutFailedImage(urls, index);
    this.setData({
      'activity.locationImageUrls': next,
      galleryIndex: clampGalleryIndex(this.data.galleryIndex, next.length),
    });
  },

  onGalleryChange(event: WechatMiniprogram.CustomEvent) {
    this.setData({ galleryIndex: Number(event.detail.current) || 0 });
  },

  prevImage() {
    this.shiftGallery(-1);
  },

  nextImage() {
    this.shiftGallery(1);
  },

  shiftGallery(step: number) {
    const count = this.data.activity?.locationImageUrls.length ?? 0;
    if (count < 2) {
      return;
    }
    this.setData({ galleryIndex: (this.data.galleryIndex + step + count) % count });
  },
});
