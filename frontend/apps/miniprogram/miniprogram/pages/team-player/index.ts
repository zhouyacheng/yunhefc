import { fetchPlayerMatches } from '../../utils/api-client';
import { ApiError } from '../../utils/request';
import { NOT_FOUND } from '../../utils/api-errors';
import { avatarInitial, avatarSrc } from '../../utils/avatar';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import {
  buildPlayerMatchRows,
  playerMatchesUrl,
  type PlayerMatchRowView,
} from '../../utils/player-matches';
import { matchDetailUrl, PAGE_PATHS } from '../../utils/routes';
import { positionText } from '../../utils/presentation';
import { positiveId, seasonYear } from '../../utils/query';
import { currentSeason, fetchSeasonOptions, mergeSeasonOptions } from '../../utils/season';
import {
  enableShareMenu,
  encodeShareQuery,
  friendShareOf,
  hideTimelineShare,
  timelineShareOf,
  type ShareTarget,
} from '../../utils/share';
import { starParts, type SkillStarMark } from '../../utils/skill';
import type { PlayerMatchesView } from '../../types/api';

interface PickerEvent {
  detail: { value: string };
}

interface PageQuery {
  playerId?: string;
  season?: string;
}

Page({
  data: {
    playerId: 0,
    seasons: [] as string[],
    seasonIndex: 0,
    view: null as PlayerMatchesView | null,
    rows: [] as PlayerMatchRowView[],
    summary: { goals: 0, assists: 0 },
    loading: true,
    error: '',
    notFound: false,
    avatarUrl: '',
    initial: '?',
    positionText: '—',
    regionText: '',
    remarkText: '',
    stars: [] as SkillStarMark[],
  },

  /** 列表加载代次登记表；随页面实例回收。 */
  loadRegistry: null as GuardedLoads | null,

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad(query: PageQuery) {
    enableShareMenu();
    const playerId = positiveId(query.playerId);
    if (playerId === null) {
      hideTimelineShare();
      this.setData({ playerId: 0, loading: false, notFound: true });
      return;
    }
    const season = seasonYear(query.season, currentSeason());
    const seasons = mergeSeasonOptions([], season);
    this.setData(
      {
        playerId,
        seasons,
        seasonIndex: Math.max(0, seasons.indexOf(season)),
      },
      () => {
        void this.load();
      },
    );
  },

  onUnload() {
    this.guardedLoads().dispose();
  },

  shareTitle(): string {
    const name = this.data.view?.player.name;
    return name ? `${name} · 球员数据` : '球员数据 · 云河FC';
  },

  shareSeason(): string {
    return this.data.seasons[this.data.seasonIndex] || currentSeason();
  },

  shareQuery(): string {
    return encodeShareQuery({ playerId: this.data.playerId, season: this.shareSeason() });
  },

  shareTarget(): ShareTarget {
    if (this.data.notFound || this.data.playerId <= 0) {
      return { title: '球队 · 云河FC', path: PAGE_PATHS.team, query: '' };
    }
    return {
      title: this.shareTitle(),
      path: playerMatchesUrl(this.data.playerId, this.shareSeason()),
      query: this.shareQuery(),
    };
  },

  onShareAppMessage(): WechatMiniprogram.Page.ICustomShareContent {
    return friendShareOf(this.shareTarget());
  },

  onShareTimeline(): WechatMiniprogram.Page.ICustomTimelineContent {
    return timelineShareOf(this.shareTarget());
  },

  async load() {
    await this.loadSeasons();
    await this.loadMatches();
  },

  async loadSeasons() {
    const selected = this.data.seasons[this.data.seasonIndex] || currentSeason();
    const seasons = await fetchSeasonOptions(selected);
    this.setData({ seasons, seasonIndex: Math.max(0, seasons.indexOf(selected)) });
  },

  async loadMatches() {
    const playerId = this.data.playerId;
    if (!playerId) {
      return;
    }
    const season = this.data.seasons[this.data.seasonIndex] || undefined;
    await this.guardedLoads().run({
      key: '',
      errorText: '加载失败，请稍后重试',
      fetch: () => fetchPlayerMatches(playerId, season),
      map: (view) => {
        const rows = buildPlayerMatchRows(view);
        const summary = rows.reduce(
          (total, row) => ({
            goals: total.goals + (Number(row.goals) || 0),
            assists: total.assists + (Number(row.assists) || 0),
          }),
          { goals: 0, assists: 0 },
        );
        return {
          view,
          rows,
          summary,
          notFound: false,
          avatarUrl: avatarSrc(view.player.avatarUrl) ?? '',
          initial: avatarInitial(view.player.name),
          positionText: positionText(view.player.position),
          regionText: view.player.region || '',
          remarkText: view.player.remark || '',
          stars: starParts(view.player.skill),
        };
      },
      fail: (error) => {
        if (error instanceof ApiError && error.code === NOT_FOUND) {
          hideTimelineShare();
          return {
            view: null,
            rows: [],
            summary: { goals: 0, assists: 0 },
            notFound: true,
            error: '',
          };
        }
        return null;
      },
      fallback: { view: null, rows: [], summary: { goals: 0, assists: 0 } },
    });
  },

  onSeasonChange(event: PickerEvent) {
    const seasonIndex = Number(event.detail.value);
    if (!Number.isInteger(seasonIndex) || seasonIndex === this.data.seasonIndex) {
      return;
    }
    this.setData({ seasonIndex });
    void this.loadMatches();
  },

  onAvatarError() {
    this.setData({ avatarUrl: '' });
  },

  onMatchTap(event: WechatMiniprogram.BaseEvent) {
    const id = positiveId(event.currentTarget.dataset.id);
    if (id === null) {
      return;
    }
    void wx.navigateTo({ url: matchDetailUrl(id) });
  },

  retry() {
    void this.loadMatches();
  },

  goBack() {
    wx.navigateBack({
      fail: () => {
        void wx.switchTab({ url: '/pages/team/index' });
      },
    });
  },
});
