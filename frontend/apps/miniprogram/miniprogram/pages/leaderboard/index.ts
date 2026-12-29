import type { LeaderboardEntry } from '../../types/api';
import { fetchLeaderboards, listMatchSeasons } from '../../utils/api-client';
import {
  buildLeaderboardRows,
  LEADERBOARD_BOARD_TABS,
  type LeaderboardBoardKey,
  type LeaderboardRowView,
} from '../../utils/leaderboard-view';
import {
  createGuardedLoads,
  refreshGuard,
  type GuardedLoads,
} from '../../utils/guarded-load';
import { playerMatchesUrl } from '../../utils/player-matches';
import { leaderboardUrl } from '../../utils/routes';
import { currentSeason, mergeSeasonOptions } from '../../utils/season';
import {
  enableShareMenu,
  encodeShareQuery,
  friendShareOf,
  timelineShareOf,
  type ShareTarget,
} from '../../utils/share';

interface PickerEvent {
  detail: { value: string };
}

interface WindowOption {
  key: string;
  label: string;
}

/** 与 shared `leaderboardMainLabel` 同口径；小程序不引共享包。 */
function mainLabel(windowKey: string): string {
  return windowKey === currentSeason() ? '当前赛季' : `${windowKey} 赛季`;
}

Page({
  data: {
    windows: [] as WindowOption[],
    windowIndex: 0,
    windowKey: '',
    boards: LEADERBOARD_BOARD_TABS,
    boardKey: 'appearances' as LeaderboardBoardKey,
    rows: [] as LeaderboardRowView[],
    summary: '',
    mainLabel: '',
    loading: true,
    error: '',
  },

  initialSeason: '',
  /** 榜单主加载的代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,
  /** 是否已成功加载过榜单；静默刷新失败时据此保留旧内容。 */
  hasLoaded: false,
  entries: [] as LeaderboardEntry[],
  failedAvatars: [] as number[],

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad(query: Record<string, string | undefined>) {
    enableShareMenu();
    const raw = query?.season;
    this.initialSeason = typeof raw === 'string' && /^\d{4}$/.test(raw) ? raw : currentSeason();
  },

  shareSeason(): string {
    return this.data.windowKey || this.initialSeason || '';
  },

  shareTarget(): ShareTarget {
    const season = this.shareSeason();
    return {
      title: season ? `排行榜 · ${season} 赛季` : '排行榜 · 云河FC',
      path: leaderboardUrl(season || undefined),
      query: encodeShareQuery({ season: season || undefined }),
    };
  },

  onShareAppMessage(): WechatMiniprogram.Page.ICustomShareContent {
    return friendShareOf(this.shareTarget());
  },

  onShareTimeline(): WechatMiniprogram.Page.ICustomTimelineContent {
    return timelineShareOf(this.shareTarget());
  },

  onShow() {
    void this.load(this.hasLoaded);
  },

  async load(silent = false) {
    await this.loadWindows();
    await this.loadBoards(silent);
  },

  /** MAT-14 赛季选项；失败不阻塞榜单，至少保留当前与已选赛季。 */
  async loadWindows() {
    const fallback = this.initialSeason || currentSeason();
    const selected = this.data.windowKey || fallback;
    let items: string[] = [];
    try {
      items = await listMatchSeasons();
    } catch {
      // 选项失败只影响下拉范围。
    }
    const seasons = mergeSeasonOptions(items, selected);
    const windows: WindowOption[] = seasons.map((season) => ({ key: season, label: season }));
    const index = Math.max(
      0,
      windows.findIndex((window) => window.key === selected),
    );
    this.setData({ windows, windowIndex: index, windowKey: windows[index].key });
  },

  /** 每个窗口只请求一次 STA-03；榜单切换仅在前端重排。 */
  async loadBoards(silent = false) {
    const windowKey = this.data.windowKey;
    this.failedAvatars = [];
    await this.guardedLoads().run({
      key: '',
      errorText: '加载失败，请稍后重试',
      // onShow 静默刷新保留旧榜单与摘要，避免切页先闪成加载态；失败时也保留旧内容并 toast。
      ...refreshGuard({
        silent,
        loaded: this.hasLoaded,
        state: this.data,
        keep: () => ({ summary: this.data.summary }),
        reset: { summary: '' },
        notify: (message) => wx.showToast({ title: message, icon: 'none' }),
        onReset: () => {
          this.entries = [];
          this.hasLoaded = false;
        },
        fallback: { rows: [], summary: '' },
      }),
      fetch: () =>
        fetchLeaderboards({
          season: windowKey,
          scope: 'season',
        }),
      map: (data) => {
        this.entries = Array.isArray(data.items) ? data.items : [];
        const rows = this.renderRows(this.data.boardKey);
        this.hasLoaded = true;
        return {
          rows,
          summary: this.summaryFor(rows.length),
          mainLabel: mainLabel(windowKey),
          error: '',
        };
      },
    });
  },

  /** 摘要仅在榜单有数据时展示；空态、加载中与失败时不展示。 */
  summaryFor(rowCount: number): string {
    if (rowCount === 0) {
      return '';
    }
    const windowKey = this.data.windowKey;
    return `${this.entries.length} 名正式球员 · ${windowKey} 赛季 · 最多延迟 1 分钟 · 点击球员姓名查看个人比赛数据`;
  },

  /** 重排当前窗口缓存；头像加载失败的球员继续回落姓名首字。 */
  renderRows(key: LeaderboardBoardKey): LeaderboardRowView[] {
    return buildLeaderboardRows(this.entries, key).map((row) =>
      this.failedAvatars.includes(row.playerId) ? { ...row, avatarUrl: '' } : row,
    );
  },

  onWindowChange(event: PickerEvent) {
    const windowIndex = Number(event.detail.value);
    if (windowIndex === this.data.windowIndex) {
      return;
    }
    const window = this.data.windows[windowIndex];
    if (!window) {
      return;
    }
    this.setData({ windowIndex, windowKey: window.key });
    void this.loadBoards();
  },

  onPlayerTap(event: WechatMiniprogram.BaseEvent) {
    const id = Number(event.currentTarget.dataset.id);
    if (!id) {
      return;
    }
    const season = this.data.windowKey || currentSeason();
    void wx.navigateTo({ url: playerMatchesUrl(id, season) });
  },

  onBoardChange(event: WechatMiniprogram.BaseEvent) {
    const key = event.currentTarget.dataset.key as LeaderboardBoardKey;
    if (!key || key === this.data.boardKey) {
      return;
    }
    const rows = this.renderRows(key);
    this.setData({ boardKey: key, rows, summary: this.summaryFor(rows.length) });
  },

  retry() {
    void this.load();
  },

  onAvatarError(event: WechatMiniprogram.BaseEvent) {
    const playerId = Number(event.currentTarget.dataset.id);
    if (!playerId || this.failedAvatars.includes(playerId)) {
      return;
    }
    this.failedAvatars = [...this.failedAvatars, playerId];
    this.setData({
      rows: this.data.rows.map((row) =>
        row.playerId === playerId ? { ...row, avatarUrl: '' } : row,
      ),
    });
  },
});
