import { fetchTeamStats, listTeamPlayers } from '../../utils/api-client';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { playerMatchesUrl } from '../../utils/player-matches';
import { currentSeason, fetchSeasonOptions } from '../../utils/season';
import { enableShareMenu, staticPageShare } from '../../utils/share';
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
    void this.load();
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

  async load() {
    await this.loadSeasonOptions();
    await this.loadPlayers();
  },

  async loadSeasonOptions() {
    const selected = this.data.seasons[this.data.seasonIndex] || currentSeason();
    const seasons = await fetchSeasonOptions(selected);
    this.setData({ seasons, seasonIndex: Math.max(0, seasons.indexOf(selected)) });
  },

  async loadPlayers() {
    const season = this.data.seasons[this.data.seasonIndex] || undefined;
    // 统计允许延迟：先渲染 PLR-01 名单，统计经 then 延迟合并；缺失时降级为「—」。
    await this.guardedLoads().run({
      key: '',
      errorText: '加载失败，请稍后重试',
      fetch: async () => {
        const statsRequest = fetchTeamStats(season).catch(() => null);
        const players = await listTeamPlayers({ all: true, season });
        return { players, statsRequest };
      },
      map: ({ players }) => ({ groups: buildTeamGroups(players, []) }),
      then: async ({ players, statsRequest }) => {
        const stats = await statsRequest;
        if (!stats) {
          return null;
        }
        return { groups: buildTeamGroups(players, stats.items || []) };
      },
      fallback: { groups: [] },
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
