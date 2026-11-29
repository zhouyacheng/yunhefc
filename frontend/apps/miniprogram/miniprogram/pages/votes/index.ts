import { listVotes } from '../../utils/api-client';
import { subscribe } from '../../utils/invalidation';
import {
  createPagedFeed,
  emptyPagedFeedState,
  type PagedFeed,
} from '../../utils/paged-feed';
import { getPermissions, getUser, sessionReady } from '../../utils/session';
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
let requestSeq = 0;
let lastError = '';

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

  booted: false,

  onLoad() {
    // 投票不对外公开，不提供右上角转发入口（02 MP17）。
    wx.hideShareMenu();
    this.createFeed();
    void this.boot(false);
  },

  onShow() {
    // 登录态可能在其它页变化；首帧由 onLoad 负责，避免重复请求。
    if (this.booted) {
      void this.boot(true);
    }
  },

  onPullDownRefresh() {
    const job = this.data.access === 'ok' && feed ? feed.load() : this.boot(true);
    void job.then(() => wx.stopPullDownRefresh());
  },

  onReachBottom() {
    if (this.data.access === 'ok') {
      void feed?.loadMore();
    }
  },

  onUnload() {
    requestSeq += 1;
    feed?.dispose();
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
      onChange: (state) => {
        this.setData({ feed: state });
        if (state.error && state.error !== lastError && state.items.length > 0) {
          wx.showToast({ title: state.error, icon: 'none' });
        }
        lastError = state.error;
      },
    });
  },

  async boot(silent: boolean): Promise<void> {
    const seq = ++requestSeq;
    if (!silent) {
      this.setData({ access: 'loading' });
    }
    await sessionReady();
    if (seq !== requestSeq) {
      return;
    }
    const access = voteAccessState(getUser(), getPermissions());
    this.setData({ access });
    this.booted = true;
    if (access !== 'ok') {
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