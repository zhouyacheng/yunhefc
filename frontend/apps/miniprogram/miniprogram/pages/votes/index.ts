import { listVotes } from '../../utils/api-client';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { subscribe } from '../../utils/invalidation';
import { createPagedFeed, emptyPagedFeedState, type PagedFeed } from '../../utils/paged-feed';
import { getPermissions, getUser } from '../../utils/session';
import {
  buildVoteCard,
  DEFAULT_VOTE_SCOPE,
  isVoteScopeKey,
  VOTE_SCOPES,
  voteAccessState,
  voteScopeParam,
  type VoteAccessState,
  type VoteCardView,
  type VoteScopeKey,
} from '../../utils/vote';

const PAGE_SIZE = 10;

/** 详情页投票/改票/撤票后失效此资源，本页在 onShow 重载列表。 */
const votes = subscribe('votes');

let feed: PagedFeed<VoteCardView> | null = null;

function emptyTextOf(scope: VoteScopeKey): string {
  if (scope === 'ongoing') {
    return '暂无进行中投票';
  }
  return scope === 'finished' ? '暂无已结束投票' : '暂无投票';
}

Page({
  data: {
    access: 'loading' as 'loading' | VoteAccessState,
    scopeOptions: VOTE_SCOPES,
    scope: DEFAULT_VOTE_SCOPE as VoteScopeKey,
    feed: emptyPagedFeedState<VoteCardView>(DEFAULT_VOTE_SCOPE, PAGE_SIZE),
    emptyText: emptyTextOf(DEFAULT_VOTE_SCOPE),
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
      initialKey: DEFAULT_VOTE_SCOPE,
      errorText: '投票加载失败，请稍后重试',
      fetchPage: async ({ key, page, pageSize }) => {
        const result = await listVotes({
          scope: voteScopeParam(key as VoteScopeKey),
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

  selectScope(event: WechatMiniprogram.BaseEvent) {
    const scope = event.currentTarget.dataset.scope;
    if (!isVoteScopeKey(scope)) {
      return;
    }
    if (scope === this.data.scope) {
      // 当前范围加载失败时，重复点击分段即重试。
      if (feed?.state.error) {
        void feed.load();
      }
      return;
    }
    this.setData({ scope, emptyText: emptyTextOf(scope) });
    feed?.setKey(scope);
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
