import { fetchTeamStats, listMatchSeasons, listTeamPlayers } from '../../utils/api-client';
import { fixedGroupVisible } from '../../utils/fixedgroup';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { currentSeason, mergeSeasonOptions } from '../../utils/season';
import { getPermissions, getUser, sessionReady } from '../../utils/session';
import { buildTeamGroups, type TeamGroupView } from '../../utils/team-view';

interface PickerEvent {
  detail: { value: string };
}

Page({
  data: {
    seasons: [] as string[],
    seasonIndex: 0,
    groups: [] as TeamGroupView[],
    loading: true,
    error: '',
    canViewFixedGroups: false,
  },

  /** 名单/统计主加载的代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onShow() {
    // 登录态可能在其它页变化；入口仅登录的正式球员与管理员可见（P-191）。
    void sessionReady().then(() => {
      this.setData({ canViewFixedGroups: fixedGroupVisible(getUser(), getPermissions()) });
    });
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

  openLeaderboard() {
    const season = this.data.seasons[this.data.seasonIndex] || currentSeason();
    void wx.navigateTo({
      url: `/pages/leaderboard/index?season=${encodeURIComponent(season)}`,
    });
  },

  goActivities() {
    void wx.navigateTo({ url: '/pages/activity/index' });
  },

  goFixedGroups() {
    void wx.navigateTo({ url: '/pages/fixed-groups/index' });
  },

  async load() {
    await this.loadSeasonOptions();
    await this.loadPlayers();
  },

  async loadSeasonOptions() {
    const selected = this.data.seasons[this.data.seasonIndex] || currentSeason();
    let items: string[] = [];
    try {
      items = await listMatchSeasons();
    } catch {
      // 选项失败不阻塞名单与统计；至少保留当前年份与已选赛季。
    }
    const seasons = mergeSeasonOptions(items, selected);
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
