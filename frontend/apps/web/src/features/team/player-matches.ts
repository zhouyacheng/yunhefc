import {
  matchScoreLine,
  matchScoreValue,
  seasonMatchText,
  type PlayerMatchesView,
  type PlayerMatchRecord,
} from '@yunhefc/shared';

export interface PlayerMatchRowView extends PlayerMatchRecord {
  dateText: string;
  seasonText: string;
  scoreText: string;
  scoreValue: string;
  goalsText: string;
  assistsText: string;
}

/** 日期只取 ISO 前 10 位（YYYY-MM-DD）；异常值降级为「—」。 */
export function playerMatchDateText(startAt: string | null | undefined): string {
  const value = (startAt ?? '').trim();
  return /^\d{4}-\d{2}-\d{2}/.test(value) ? value.slice(0, 10) : '—';
}

/** PLR-10 逐场行展示口径：日期、赛季场次、对阵比分、进球、助攻。 */
export function buildPlayerMatchRows(view: PlayerMatchesView | null): PlayerMatchRowView[] {
  return (view?.items ?? []).map((row) => ({
    ...row,
    dateText: playerMatchDateText(row.startAt),
    seasonText: seasonMatchText(row),
    scoreText: matchScoreLine(row),
    scoreValue: matchScoreValue(row),
    goalsText: String(row.goals ?? 0),
    assistsText: String(row.assists ?? 0),
  }));
}
