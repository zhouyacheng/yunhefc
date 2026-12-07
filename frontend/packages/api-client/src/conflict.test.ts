import { describe, expect, it, vi } from 'vitest';

import { ApiError } from './errors';
import { resolveWriteConflict, writeConflict } from './conflict';

function apiError(code: number, data?: unknown): ApiError {
  return new ApiError({ status: 409, code, message: `code ${code}`, data });
}

describe('writeConflict 分类矩阵', () => {
  it('match 域：40901 version、40902/40903 refresh、40905 state', () => {
    expect(writeConflict(apiError(40901), 'match')).toEqual({ kind: 'version', code: 40901 });
    expect(writeConflict(apiError(40902), 'match')).toEqual({ kind: 'refresh', code: 40902 });
    expect(writeConflict(apiError(40903), 'match')).toEqual({ kind: 'refresh', code: 40903 });
    expect(writeConflict(apiError(40905), 'match')).toEqual({ kind: 'state', code: 40905 });
  });

  it('activity 域：40901 version、40916/40917/40918 state、40919 不入集合返回 null', () => {
    expect(writeConflict(apiError(40901), 'activity')).toEqual({ kind: 'version', code: 40901 });
    expect(writeConflict(apiError(40916), 'activity')).toEqual({ kind: 'state', code: 40916 });
    expect(writeConflict(apiError(40917), 'activity')).toEqual({ kind: 'state', code: 40917 });
    expect(writeConflict(apiError(40918), 'activity')).toEqual({ kind: 'state', code: 40918 });
    // 40919 报名忙：刷新无意义，web/MP 现口径均不入集合。
    expect(writeConflict(apiError(40919), 'activity')).toBeNull();
  });

  it('vote 域：40901 version、40921 state（统一 MP 防御集）', () => {
    expect(writeConflict(apiError(40901), 'vote')).toEqual({ kind: 'version', code: 40901 });
    expect(writeConflict(apiError(40921), 'vote')).toEqual({ kind: 'state', code: 40921 });
  });

  it('event 与 lineup 域：40901 version、40905 state', () => {
    expect(writeConflict(apiError(40901), 'event')).toEqual({ kind: 'version', code: 40901 });
    expect(writeConflict(apiError(40905), 'event')).toEqual({ kind: 'state', code: 40905 });
    expect(writeConflict(apiError(40901), 'lineup')).toEqual({ kind: 'version', code: 40901 });
    expect(writeConflict(apiError(40905), 'lineup')).toEqual({ kind: 'state', code: 40905 });
  });

  it('grouping 域：40905/40911 state、40901 不入集合返回 null', () => {
    expect(writeConflict(apiError(40905), 'grouping')).toEqual({ kind: 'state', code: 40905 });
    expect(writeConflict(apiError(40911), 'grouping')).toEqual({ kind: 'state', code: 40911 });
    expect(writeConflict(apiError(40901), 'grouping')).toBeNull();
  });

  it('ledger 域：仅 40901 version', () => {
    expect(writeConflict(apiError(40901), 'ledger')).toEqual({ kind: 'version', code: 40901 });
    expect(writeConflict(apiError(40921), 'ledger')).toBeNull();
  });

  it('fixedgroup 域：40923/40924/40925 state、40922 不入集合返回 null', () => {
    expect(writeConflict(apiError(40923), 'fixedgroup')).toEqual({ kind: 'state', code: 40923 });
    expect(writeConflict(apiError(40924), 'fixedgroup')).toEqual({ kind: 'state', code: 40924 });
    expect(writeConflict(apiError(40925), 'fixedgroup')).toEqual({ kind: 'state', code: 40925 });
    // 40922 仅 GRP-03 策略 2 使用，B16 写操作不产生。
    expect(writeConflict(apiError(40922), 'fixedgroup')).toBeNull();
  });

  it('跨域隔离：40921∉match、40905∉vote、40902∉activity', () => {
    expect(writeConflict(apiError(40921), 'match')).toBeNull();
    expect(writeConflict(apiError(40905), 'vote')).toBeNull();
    expect(writeConflict(apiError(40902), 'activity')).toBeNull();
  });

  it('非 ApiError 输入一律 null', () => {
    expect(writeConflict(new Error('boom'), 'match')).toBeNull();
    expect(writeConflict('40901', 'match')).toBeNull();
    expect(writeConflict(null, 'match')).toBeNull();
    expect(writeConflict({ code: 40901, message: 'plain' }, 'match')).toBeNull();
  });

  it('家族外码全域 null', () => {
    const outsiders = [40001, 40401, 40904, 40907, 40913, 40915, 42201, 42203, 42901];
    const domains = [
      'match',
      'activity',
      'vote',
      'event',
      'lineup',
      'grouping',
      'ledger',
      'fixedgroup',
    ] as const;
    for (const domain of domains) {
      for (const code of outsiders) {
        expect(writeConflict(apiError(code), domain), `${domain}/${code}`).toBeNull();
      }
    }
  });

  it('currentVersion：仅 40901 payload 有数字时提取，缺失或畸形不带', () => {
    expect(writeConflict(apiError(40901, { currentVersion: 7 }), 'match')).toEqual({
      kind: 'version',
      code: 40901,
      currentVersion: 7,
    });
    expect(writeConflict(apiError(40901, null), 'match')).toEqual({ kind: 'version', code: 40901 });
    expect(writeConflict(apiError(40901, { currentVersion: '7' }), 'match')).toEqual({
      kind: 'version',
      code: 40901,
    });
    // 非 40901 的域内码即使带 payload 也不提取（05 §2.3 契约仅 40901 携带）。
    expect(writeConflict(apiError(40921, { currentVersion: 7 }), 'vote')).toEqual({
      kind: 'state',
      code: 40921,
    });
  });
});

describe('resolveWriteConflict 刷新编排', () => {
  it('冲突：恰好刷新一次并返回分类结果', async () => {
    const refresh = vi.fn().mockResolvedValue(undefined);
    const result = await resolveWriteConflict(
      apiError(40901, { currentVersion: 3 }),
      'vote',
      refresh,
    );
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(result).toEqual({ kind: 'version', code: 40901, currentVersion: 3 });
  });

  it('非冲突：不刷新并返回 null', async () => {
    const refresh = vi.fn();
    const result = await resolveWriteConflict(apiError(40904), 'match', refresh);
    expect(result).toBeNull();
    expect(refresh).not.toHaveBeenCalled();
  });

  it('refresh 异常向上抛出', async () => {
    const refresh = vi.fn().mockRejectedValue(new Error('refresh failed'));
    await expect(resolveWriteConflict(apiError(40921), 'vote', refresh)).rejects.toThrow(
      'refresh failed',
    );
  });
});
