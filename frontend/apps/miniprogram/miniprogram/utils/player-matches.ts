// 与 Web features/team/player-matches.ts 及 shared matchScoreLine/seasonMatchText 同口径；小程序不引共享包，靠 Vitest 锁定。
import type { PlayerMatchesView, PlayerMatchRecord } from '../types/api';
import { seasonMatchText } from './presentation';

export interface PlayerMatchRowView extends PlayerMatchRecord {
  dateText: string;
  seasonText: string;
  scoreText: string;
  scoreValue: string;
  goalsText: string;
  assistsText: string;
}

/** MP20 球员个人比赛数据页路径，保留所选赛季。 */
export function playerMatchesUrl(playerId: number, season: string): string {
  return `/pages/team-player/index?playerId=${playerId}&season=${encodeURIComponent(season)}`;
}

/** 日期只取 ISO 前 10 位（YYYY-MM-DD）；异常值降级为「—」。 */
export function playerMatchDateText(startAt: string | null | undefined): string {
  const value = (startAt ?? '').trim();
  return /^\d{4}-\d{2}-\d{2}/.test(value) ? value.slice(0, 10) : '—';
}

/** 对阵比分文案：橙队 1:0 兰队；比分缺失时降级为主队 VS 客队。 */
export function playerMatchScoreText(match: {
  homeTeamName: string;
  awayTeamName: string;
  scoreHome: number | null;
  scoreAway: number | null;
}): string {
  const home = match.homeTeamName || '主队';
  const away = match.awayTeamName || '客队';
  if (match.scoreHome === null || match.scoreAway === null) {
    return `${home} VS ${away}`;
  }
  return `${home} ${match.scoreHome}:${match.scoreAway} ${away}`;
}

/** PLR-10 逐场行展示口径：日期、赛季场次、对阵比分、进球、助攻。 */
export function buildPlayerMatchRows(view: PlayerMatchesView | null): PlayerMatchRowView[] {
  return (view?.items ?? []).map((row) => ({
    ...row,
    dateText: playerMatchDateText(row.startAt),
    seasonText: seasonMatchText(row),
    scoreText: playerMatchScoreText(row),
    scoreValue:
      row.scoreHome === null || row.scoreAway === null
        ? 'VS'
        : `${row.scoreHome} : ${row.scoreAway}`,
    goalsText: String(row.goals ?? 0),
    assistsText: String(row.assists ?? 0),
  }));
}
