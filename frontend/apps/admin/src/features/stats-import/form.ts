/** B19 表单纯逻辑（02 §6.21、05 §3.14 STA-04~07）；页面与单测共用。 */
import { ERROR_CODES, isApiError } from '@yunhefc/api-client';
import type { StatsImportAdminSummary } from '@yunhefc/shared';
import {
  STATS_IMPORT_COUNT_MAX,
  STATS_IMPORT_HISTORY_SEASON,
  STATS_IMPORT_LEGACY_ID_MAX,
  STATS_IMPORT_SOURCE_MAX,
} from '@yunhefc/shared';

import type { StatsImportCreateBody } from './api';

const ERROR_FIELD_NAMES = [
  'playerId',
  'season',
  'source',
  'legacyPlayerId',
  'appearances',
  'goals',
  'assists',
] as const;
const ERROR_FIELDS: ReadonlySet<string> = new Set(ERROR_FIELD_NAMES);
const SEASON_PATTERN = new RegExp(`^(\\d{4}|${STATS_IMPORT_HISTORY_SEASON})$`);
const SOURCE_PATTERN = new RegExp(`^[A-Za-z0-9_.-]{1,${STATS_IMPORT_SOURCE_MAX}}$`);

export interface StatsImportFormState {
  playerId: number | null;
  season: string;
  source: string;
  legacyPlayerId: string;
  appearances: string;
  goals: string;
  assists: string;
}

export type StatsImportFormErrorField = (typeof ERROR_FIELD_NAMES)[number];

export function emptyStatsImportForm(): StatsImportFormState {
  return {
    playerId: null,
    season: '',
    source: '',
    legacyPlayerId: '',
    appearances: '0',
    goals: '0',
    assists: '0',
  };
}

export function statsImportFormOf(row: StatsImportAdminSummary): StatsImportFormState {
  return {
    playerId: row.playerId,
    season: row.season,
    source: row.source,
    legacyPlayerId: row.legacyPlayerId,
    appearances: String(row.appearances),
    goals: String(row.goals),
    assists: String(row.assists),
  };
}

function countError(value: string, label: string): string | null {
  const normalized = value.trim();
  if (!normalized) {
    return `请输入${label}`;
  }
  if (!/^\d+$/.test(normalized)) {
    return `${label}必须为非负整数`;
  }
  const parsed = Number(normalized);
  if (!Number.isSafeInteger(parsed) || parsed > STATS_IMPORT_COUNT_MAX) {
    return `${label}不能超过 ${STATS_IMPORT_COUNT_MAX}`;
  }
  return null;
}

function parseCount(value: string): number {
  return Number(value.trim());
}

/** 40001 的 data.details 字段级映射；非 40001 或未知字段忽略。 */
export function statsImportFieldErrors(
  caught: unknown,
): Partial<Record<StatsImportFormErrorField, string>> {
  if (!isApiError(caught) || caught.code !== ERROR_CODES.VALIDATION_FAILED) {
    return {};
  }
  const details = (caught.data as { details?: unknown } | undefined)?.details;
  if (!details || typeof details !== 'object' || Array.isArray(details)) {
    return {};
  }
  const mapped: Partial<Record<StatsImportFormErrorField, string>> = {};
  for (const [field, message] of Object.entries(details as Record<string, unknown>)) {
    if (typeof message === 'string' && ERROR_FIELDS.has(field as StatsImportFormErrorField)) {
      mapped[field as StatsImportFormErrorField] = message;
    }
  }
  return mapped;
}

/** 字段级校验；键名与 05 STA-05/06 的 40001 details 字段一致。 */
export function statsImportFormErrors(
  form: StatsImportFormState,
): Partial<Record<StatsImportFormErrorField, string>> {
  const errors: Partial<Record<StatsImportFormErrorField, string>> = {};
  if (form.playerId === null) {
    errors.playerId = '请选择球员';
  }
  const season = form.season;
  if (!season) {
    errors.season = '请输入赛季';
  } else if (!SEASON_PATTERN.test(season)) {
    errors.season = `赛季必须为四位年份或 ${STATS_IMPORT_HISTORY_SEASON}`;
  }
  const source = form.source;
  if (!source) {
    errors.source = '请输入来源';
  } else if (!SOURCE_PATTERN.test(source)) {
    errors.source = `来源仅支持字母、数字、下划线、点和短横线，最长 ${STATS_IMPORT_SOURCE_MAX} 字`;
  }
  const legacyPlayerId = form.legacyPlayerId;
  if (!legacyPlayerId.trim()) {
    errors.legacyPlayerId = '请输入旧系统球员 ID';
  } else if (legacyPlayerId !== legacyPlayerId.trim()) {
    errors.legacyPlayerId = '旧系统球员 ID 不能包含首尾空白';
  } else if (legacyPlayerId.length > STATS_IMPORT_LEGACY_ID_MAX) {
    errors.legacyPlayerId = `旧系统球员 ID 不能超过 ${STATS_IMPORT_LEGACY_ID_MAX} 字`;
  }
  const appearancesError = countError(form.appearances, '出场次数');
  if (appearancesError) {
    errors.appearances = appearancesError;
  }
  const goalsError = countError(form.goals, '进球数');
  if (goalsError) {
    errors.goals = goalsError;
  }
  const assistsError = countError(form.assists, '助攻数');
  if (assistsError) {
    errors.assists = assistsError;
  }
  return errors;
}

export function statsImportPayload(form: StatsImportFormState): StatsImportCreateBody | null {
  if (form.playerId === null) {
    return null;
  }
  return {
    playerId: form.playerId,
    season: form.season,
    source: form.source,
    legacyPlayerId: form.legacyPlayerId,
    appearances: parseCount(form.appearances),
    goals: parseCount(form.goals),
    assists: parseCount(form.assists),
  };
}

/** 编辑只提交变更字段，避免球员档案缺失/停用时未改的 playerId 触发校验失败。 */
export function statsImportChangedPayload(
  form: StatsImportFormState,
  original: StatsImportAdminSummary,
): Partial<StatsImportCreateBody> | null {
  const payload = statsImportPayload(form);
  if (!payload) {
    return null;
  }
  const changed: Partial<StatsImportCreateBody> = {};
  if (payload.playerId !== original.playerId) {
    changed.playerId = payload.playerId;
  }
  if (payload.season !== original.season) {
    changed.season = payload.season;
  }
  if (payload.source !== original.source) {
    changed.source = payload.source;
  }
  if (payload.legacyPlayerId !== original.legacyPlayerId) {
    changed.legacyPlayerId = payload.legacyPlayerId;
  }
  if (payload.appearances !== original.appearances) {
    changed.appearances = payload.appearances;
  }
  if (payload.goals !== original.goals) {
    changed.goals = payload.goals;
  }
  if (payload.assists !== original.assists) {
    changed.assists = payload.assists;
  }
  return changed;
}
