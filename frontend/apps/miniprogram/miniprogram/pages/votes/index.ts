// P-212：本页路由已在 app.json 取消注册，文件暂保留但不可达。
import { listVotes } from '../../utils/api-client';
import { currentShanghaiMonth } from '../../utils/datetime';
import { filterDrawerHandlers } from '../../utils/filter-drawer';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { subscribe } from '../../utils/invalidation';
import { createPagedFeed, emptyPagedFeedState, type PagedFeed } from '../../utils/paged-feed';
import { getPermissions, getUser } from '../../utils/session';
import {
  TIME_FILTER_MAX,
  TIME_FILTER_MIN,
  patchMonth,
  patchRange,
  rangeError,
} from '../../utils/time-filter';
import {
  buildVoteCard,
  voteAccessState,
  type VoteAccessState,
  type VoteCardView,
} from '../../utils/vote';
import {
  DEFAULT_VOTE_FILTERS,
  DEFAULT_VOTE_KEY,
  DEFAULT_VOTE_STATUS_INDEX,
  parseVoteFeedKey,
  VOTE_STATUS_FILTER_OPTIONS,
  voteFeedKey,
  voteFiltersFromState,
  voteListQuery,
  type VoteFilters,
} from '../../utils/vote-query';

const PAGE_SIZE = 10;

/** 详情页投票/改票/撤票后失效此资源，本页在 onShow 重载列表。 */
const votes = subscribe('votes');

let feed: PagedFeed<VoteCardView> | null = null;

function emptyTextOf(status: VoteFilters['status']): string {
  if (status === 0) {
    return '暂无进行中投票';
  }
  if (status === 1) {
    return '暂无已结束投票';
  }
  return status === 2 ? '暂无已取消投票' : '暂无投票';
}

Page({
  ...filterDrawerHandlers,

  data: {
    access: 'loading' as 'loading' | VoteAccessState,
    feed: emptyPagedFeedState<VoteCardView>(DEFAULT_VOTE_KEY, PAGE_SIZE),
    emptyText: emptyTextOf(DEFAULT_VOTE_FILTERS.status),
    statusOptions: VOTE_STATUS_FILTER_OPTIONS,
    statusIndex: DEFAULT_VOTE_STATUS_INDEX,
    month: '',
    startDate: '',
    endDate: '',
    timeFilterMin: TIME_FILTER_MIN,
    timeFilterMax: TIME_FILTER_MAX,
    monthPickerDraft: `${currentShanghaiMonth()}-01`,
    rangeDraftStart: '',
    rangeDraftEnd: '',
    rangeOpen: false,
    filtersOpen: false,
  },

  /** boot 门禁 + feed 释放共用的代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad() {
    // 投票不对外公开，不提供右上角转发入口（02 MP17）。
    wx.hideShareMenu();
    this.createFeed();
    void this.guardedLoads().boot({
      pending: { access: 'loading' },
      resolve: () => ({ access: voteAccessState(getUser(), getPermissions()) }),
      after: async (patch) => {
        if (patch.access !== 'ok') {
          return;
        }
        if (!feed) {
          this.createFeed();
        }
        // 已加载的列表保留分页位置；详情页写操作失效或首次进入时才重载。
        if (votes.consume() || !feed?.state.loaded) {
          await feed?.load();
        }
      },
    });
  },

  onShow() {
    // 登录态可能在其它页变化；首帧由 onLoad 负责，避免重复请求。
    void this.guardedLoads().refresh();
  },

  onPullDownRefresh() {
    const job = this.data.access === 'ok' && feed ? feed.load() : this.guardedLoads().refresh();
    void Promise.resolve(job).then(() => wx.stopPullDownRefresh());
  },

  onReachBottom() {
    if (this.data.access === 'ok') {
      void feed?.loadMore();
    }
  },

  onUnload() {
    this.guardedLoads().dispose();
    feed = null;
  },

  createFeed() {
    feed = createPagedFeed<VoteCardView>({
      pageSize: PAGE_SIZE,
      initialKey: DEFAULT_VOTE_KEY,
      errorText: '投票加载失败，请稍后重试',
      fetchPage: async ({ key, page, pageSize }) => {
        const result = await listVotes({
          ...voteListQuery(parseVoteFeedKey(key)),
          page,
          pageSize,
        });
        return { ...result, items: result.items.map(buildVoteCard) };
      },
      onChange: (state) => this.setData({ feed: state }),
    });
    this.guardedLoads().manage(feed);
  },

  goLogin() {
    void wx.navigateTo({ url: '/pages/login/index' });
  },

  /** 重置筛选：恢复默认状态「进行中」，并清空时间条件。 */
  resetFilters() {
    const filters: VoteFilters = {
      status: DEFAULT_VOTE_FILTERS.status,
      month: '',
      startDate: '',
      endDate: '',
    };
    this.setData({
      statusIndex: DEFAULT_VOTE_STATUS_INDEX,
      emptyText: emptyTextOf(filters.status),
      ...patchMonth(''),
      monthPickerDraft: `${currentShanghaiMonth()}-01`,
      rangeDraftStart: '',
      rangeDraftEnd: '',
    });
    if (!feed) {
      return;
    }
    const key = voteFeedKey(filters);
    if (key === feed.state.key) {
      if (!feed.state.loaded || feed.state.error || feed.state.items.length === 0) {
        void feed.load();
      }
      return;
    }
    feed.setKey(key);
  },

  onStatusChange(event: WechatMiniprogram.PickerChange) {
    const statusIndex = Number(event.detail.value);
    this.setData({
      statusIndex,
      emptyText: emptyTextOf(VOTE_STATUS_FILTER_OPTIONS[statusIndex]?.value ?? ''),
    });
    this.applyFilters();
  },

  onMonthChange(event: WechatMiniprogram.PickerChange) {
    const month = String(event.detail.value).slice(0, 7);
    this.setData({
      ...patchMonth(month),
      monthPickerDraft: `${month}-01`,
      rangeDraftStart: '',
      rangeDraftEnd: '',
    });
    this.applyFilters();
  },

  clearMonth() {
    this.setData({ month: '', monthPickerDraft: `${currentShanghaiMonth()}-01` });
    this.applyFilters();
  },

  /** 清空后原生 picker 默认停在当月，重复确认不会触发 change；提供显式恢复入口。 */
  selectCurrentMonth() {
    const month = currentShanghaiMonth();
    this.setData({
      ...patchMonth(month),
      monthPickerDraft: `${month}-01`,
      rangeDraftStart: '',
      rangeDraftEnd: '',
    });
    this.applyFilters();
  },

  openRange() {
    this.setData({
      rangeOpen: true,
      rangeDraftStart: this.data.startDate,
      rangeDraftEnd: this.data.endDate,
    });
  },

  closeRange() {
    this.setData({ rangeOpen: false });
  },

  onRangeStartChange(event: WechatMiniprogram.PickerChange) {
    this.setData({ rangeDraftStart: String(event.detail.value) });
  },

  onRangeEndChange(event: WechatMiniprogram.PickerChange) {
    this.setData({ rangeDraftEnd: String(event.detail.value) });
  },

  confirmRange() {
    const { rangeDraftStart: startDate, rangeDraftEnd: endDate } = this.data;
    const error = rangeError(startDate, endDate);
    if (error) {
      wx.showToast({ title: error, icon: 'none' });
      return;
    }
    this.setData({ ...patchRange(startDate, endDate), rangeOpen: false });
    this.applyFilters();
  },

  clearRange() {
    this.setData({
      startDate: '',
      endDate: '',
      rangeDraftStart: '',
      rangeDraftEnd: '',
      rangeOpen: false,
    });
    this.applyFilters();
  },

  applyFilters() {
    const filters = voteFiltersFromState({
      statusIndex: this.data.statusIndex,
      month: this.data.month,
      startDate: this.data.startDate,
      endDate: this.data.endDate,
    });
    const key = voteFeedKey(filters);
    if (key === feed?.state.key) {
      return;
    }
    void wx.pageScrollTo({ scrollTop: 0 });
    feed?.setKey(key);
  },

  retry() {
    void feed?.load();
  },

  goDetail(event: WechatMiniprogram.BaseEvent) {
    const id = Number(event.currentTarget.dataset.id);
    if (!id) {
      return;
    }
    void wx.navigateTo({ url: `/pages/vote-detail/index?id=${id}` });
  },
});
