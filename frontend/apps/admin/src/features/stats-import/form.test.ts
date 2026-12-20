import { ApiError } from '@yunhefc/api-client';
import { describe, expect, it } from 'vitest';

import {
  emptyStatsImportForm,
  statsImportChangedPayload,
  statsImportFieldErrors,
  statsImportFormErrors,
  statsImportFormOf,
  statsImportPayload,
} from './form';

describe('stats import form', () => {
  it('requires player, season, source and legacy id', () => {
    expect(statsImportFormErrors(emptyStatsImportForm())).toEqual({
      playerId: '请选择球员',
      season: '请输入赛季',
      source: '请输入来源',
      legacyPlayerId: '请输入旧系统球员 ID',
    });
  });

  it('validates season, source, legacy id and counts', () => {
    const form = {
      playerId: 1,
      season: '26',
      source: 'bad source',
      legacyPlayerId: '1'.repeat(256),
      appearances: '-1',
      goals: '1.5',
      assists: '1000001',
    };
    expect(statsImportFormErrors(form)).toEqual({
      season: '赛季必须为四位年份或 HIST',
      source: '来源仅支持字母、数字、下划线、点和短横线，最长 64 字',
      legacyPlayerId: '旧系统球员 ID 不能超过 255 字',
      appearances: '出场次数必须为非负整数',
      goals: '进球数必须为非负整数',
      assists: '助攻数不能超过 1000000',
    });
  });

  it('rejects surrounding whitespace instead of silently trimming', () => {
    const form = {
      playerId: 1,
      season: ' 2026 ',
      source: ' legacy_leaderboard_2024_2026 ',
      legacyPlayerId: ' 15 ',
      appearances: '1',
      goals: '1',
      assists: '1',
    };
    expect(statsImportFormErrors(form)).toEqual({
      season: '赛季必须为四位年份或 HIST',
      source: '来源仅支持字母、数字、下划线、点和短横线，最长 64 字',
      legacyPlayerId: '旧系统球员 ID 不能包含首尾空白',
    });
  });

  it('accepts HIST and valid counts, trims and maps payload', () => {
    expect(statsImportPayload(emptyStatsImportForm())).toBeNull();
    const form = {
      playerId: 5,
      season: 'HIST',
      source: 'legacy_leaderboard_2024_2026',
      legacyPlayerId: '15,20',
      appearances: '42',
      goals: '54',
      assists: '27',
    };
    expect(statsImportFormErrors(form)).toEqual({});
    expect(statsImportPayload(form)).toEqual({
      playerId: 5,
      season: 'HIST',
      source: 'legacy_leaderboard_2024_2026',
      legacyPlayerId: '15,20',
      appearances: 42,
      goals: 54,
      assists: 27,
    });
  });

  it('builds an edit payload with changed fields only', () => {
    const row = {
      id: 1,
      playerId: 7,
      playerName: null,
      playerJersey: null,
      season: '2026',
      source: 'legacy_leaderboard_2024_2026',
      legacyPlayerId: '15',
      appearances: 3,
      goals: 2,
      assists: 1,
      importedAt: '',
      createdBy: null,
      createdByName: null,
      createdAt: '',
      updatedAt: '',
    };
    expect(statsImportChangedPayload(statsImportFormOf(row), row)).toEqual({});
    const changed = { ...statsImportFormOf(row), goals: '5', legacyPlayerId: '15,16' };
    expect(statsImportChangedPayload(changed, row)).toEqual({
      goals: 5,
      legacyPlayerId: '15,16',
    });
  });

  it('maps 40001 details into known form fields', () => {
    const error = new ApiError({
      status: 400,
      code: 40001,
      message: '参数/字段校验失败',
      data: { details: { source: '来源格式错误', body: '其他错误', unknown: '忽略' } },
    });
    expect(statsImportFieldErrors(error)).toEqual({
      source: '来源格式错误',
    });
    expect(statsImportFieldErrors(new Error('network'))).toEqual({});
  });

  it('maps a row back to the form', () => {
    expect(
      statsImportFormOf({
        id: 1,
        playerId: 7,
        playerName: '张三',
        playerJersey: 9,
        season: '2026',
        source: 'legacy_leaderboard_2024_2026',
        legacyPlayerId: '15',
        appearances: 3,
        goals: 2,
        assists: 1,
        importedAt: '',
        createdBy: null,
        createdByName: null,
        createdAt: '',
        updatedAt: '',
      }),
    ).toEqual({
      playerId: 7,
      season: '2026',
      source: 'legacy_leaderboard_2024_2026',
      legacyPlayerId: '15',
      appearances: '3',
      goals: '2',
      assists: '1',
    });
  });
});
