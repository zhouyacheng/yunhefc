import { fetchCurrentFixedGroups } from '../../utils/api-client';
import {
  buildFixedGroupBoard,
  fixedGroupAccessState,
  type FixedGroupAccessState,
  type FixedGroupBoardView,
} from '../../utils/fixedgroup';
import {
  createGuardedLoads,
  refreshGuard,
  type GuardedLoads,
} from '../../utils/guarded-load';
import { getPermissions, getUser } from '../../utils/session';

/** MP19 季度固定小组只读公示（02 §5.18/§5.8、05 §3.21 FGR-01）：无写操作与分享入口。 */
Page({
  data: {
    access: 'loading' as 'loading' | FixedGroupAccessState,
    board: null as FixedGroupBoardView | null,
    loading: false,
    error: '',
  },

  /** 门禁与公示加载共用的代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad() {
    // 固定小组不对外公开，不提供右上角转发入口（02 MP19）。
    wx.hideShareMenu();
    void this.guardedLoads().boot({
      pending: { access: 'loading' },
      resolve: () => ({ access: fixedGroupAccessState(getUser(), getPermissions()) }),
      after: async (patch) => {
        if (patch.access === 'ok') {
          // 首次进入显示加载态；onShow 复核时已有内容则静默刷新。
          await this.load(this.data.board !== null);
        }
      },
    });
  },

  onShow() {
    // 登录态可能在其它页变化；首帧由 onLoad 负责，避免重复请求。
    void this.guardedLoads().refresh();
  },

  onPullDownRefresh() {
    const job = this.data.access === 'ok' ? this.load(true) : this.guardedLoads().refresh();
    void Promise.resolve(job).then(() => wx.stopPullDownRefresh());
  },

  onUnload() {
    this.guardedLoads().dispose();
  },

  async load(silent: boolean) {
    await this.guardedLoads().run({
      key: '',
      errorText: '固定小组加载失败，请稍后重试',
      ...refreshGuard({
        silent,
        loaded: this.data.board !== null,
        state: this.data,
        notify: (message) => wx.showToast({ title: message, icon: 'none' }),
        fallback: { board: null },
      }),
      fetch: () => fetchCurrentFixedGroups(),
      map: (view) => ({ board: buildFixedGroupBoard(view), error: '' }),
    });
  },

  retry() {
    void this.load(false);
  },

  goLogin() {
    void wx.navigateTo({ url: '/pages/login/index' });
  },
});
