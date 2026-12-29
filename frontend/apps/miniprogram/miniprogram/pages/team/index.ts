import { fetchTeamStats, listTeamPlayers } from '../../utils/api-client';
import {
  createGuardedLoads,
  refreshGuard,
  type GuardedLoads,
} from '../../utils/guarded-load';
import { playerMatchesUrl } from '../../utils/player-matches';
import { currentSeason, fetchSeasonOptions } from '../../utils/season';
import { enableShareMenu, staticPageShare } from '../../utils/share';
import { flushWebviewPreload, scheduleWebviewPreload } from '../../utils/webview-preload';
import { PAGE_PATHS } from '../../utils/routes';
import { buildTeamGroups, type TeamGroupView } from '../../utils/team-view';

interface PickerEvent {
  detail: { value: string };
}

Page({
  ...staticPageShare('球队 · 云河FC', PAGE_PATHS.team),

  data: {
    seasons: [] as string[],
    seasonIndex: 0,
    groups: [] as TeamGroupView[],
    loading: true,
    error: '',
  },

  /** 名单/统计主加载的代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,
  /** 是否已成功加载过名单；静默刷新失败时据此保留旧内容。 */
  hasLoaded: false,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad() {
    enableShareMenu();
  },

  onShow() {
    scheduleWebviewPreload();
    void this.load(this.hasLoaded);
  },

  onHide() {
    flushWebviewPreload();
  },

  onSeasonChange(event: PickerEvent) {
    const seasonIndex = Number(event.detail.value);
    if (seasonIndex === this.data.seasonIndex) {
      return;
    }
    this.setData({ seasonIndex });
    void this.loadPlayers();
  },

  onPlayerTap(event: WechatMiniprogram.BaseEvent) {
    const id = Number(event.currentTarget.dataset.id);
    if (!id) {
      return;
    }
    const season = this.data.seasons[this.data.seasonIndex] || currentSeason();
    void wx.navigateTo({ url: playerMatchesUrl(id, season) });
  },

  async load(silent = false) {
    await this.loadSeasonOptions();
    await this.loadPlayers(silent);
  },

  async loadSeasonOptions() {
    const selected = this.data.seasons[this.data.seasonIndex] || currentSeason();
    try {
      const seasons = await fetchSeasonOptions(selected);
      this.setData({ seasons, seasonIndex: Math.max(0, seasons.indexOf(selected)) });
    } catch {
      // 赛季选项失败不阻塞名单加载，保留现有选项。
    }
  },

  async loadPlayers(silent = false) {
    const season = this.data.seasons[this.data.seasonIndex] || undefined;
    // 统计允许延迟：先渲染 PLR-01 名单，统计经 then 延迟合并；缺失时降级为「—」。
    await this.guardedLoads().run({
      key: '',
      errorText: '加载失败，请稍后重试',
      ...refreshGuard({
        silent,
        loaded: this.hasLoaded,
        state: this.data,
        notify: (message) => wx.showToast({ title: message, icon: 'none' }),
        onReset: () => {
          this.hasLoaded = false;
        },
        fallback: { groups: [] },
      }),
      fetch: async () => {
        const statsRequest = fetchTeamStats(season).catch(() => null);
        const players = await listTeamPlayers({ all: true, season });
        return { players, statsRequest };
      },
      map: ({ players }) => {
        this.hasLoaded = true;
        return { groups: buildTeamGroups(players, []), error: '' };
      },
      then: async ({ players, statsRequest }) => {
        const stats = await statsRequest;
        if (!stats) {
          return null;
        }
        return { groups: buildTeamGroups(players, stats.items || []) };
      },
    });
  },

  onAvatarError(event: WechatMiniprogram.BaseEvent) {
    const id = Number(event.currentTarget.dataset.id);
    if (!id) {
      return;
    }
    this.setData({
      groups: this.data.groups.map((group) => ({
        ...group,
        players: group.players.map((player) =>
          player.id === id ? { ...player, avatarUrl: '' } : player,
        ),
      })),
    });
  },

  retry() {
    void this.loadPlayers();
  },
});
