/** B19 历史排行榜导入数据共享类型与展示口径（05 §3.14 STA-04~07、02 §6.21）。 */

export const STATS_IMPORT_HISTORY_SEASON = 'HIST';
export const STATS_IMPORT_SOURCE_MAX = 64;
export const STATS_IMPORT_LEGACY_ID_MAX = 255;
export const STATS_IMPORT_KEYWORD_MAX = 100;
export const STATS_IMPORT_COUNT_MAX = 1_000_000;

export interface StatsImportAdminSummary {
  id: number;
  playerId: number;
  playerName: string | null;
  playerJersey: number | null;
  season: string;
  source: string;
  legacyPlayerId: string;
  appearances: number;
  goals: number;
  assists: number;
  importedAt: string;
  /** 创建人用户 ID；存量导入数据为 null。 */
  createdBy: number | null;
  createdByName: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface StatsImportDeleteResult {
  deleted: boolean;
}

/** 赛季展示：HIST 标注为 2024–2025 合并历史，其余原样展示年份。 */
export function statsImportSeasonText(season: string): string {
  return season === STATS_IMPORT_HISTORY_SEASON ? 'HIST（2024–2025 合并历史）' : season;
}

/** 球员展示：姓名 #号码；球员档案缺失时回退为玩家 ID。 */
export function statsImportPlayerText(row: {
  playerId: number;
  playerName: string | null;
  playerJersey: number | null;
}): string {
  if (!row.playerName) {
    return `球员 #${row.playerId}`;
  }
  return row.playerJersey === null ? row.playerName : `${row.playerName} #${row.playerJersey}`;
}
