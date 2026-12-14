import type { ActivitySignupRow, Page, PlayerAdmin } from '@yunhefc/shared';
import { describe, expect, it, vi } from 'vitest';

import { collectAllPages } from '../paging/collect-pages';
import { pickSignupCandidates } from '../players/candidates';
import {
  buildAddSignupRequest,
  loadConfirmedPlayerIds,
  rosterPageForNewSignup,
} from './add-signup';

function page<T>(items: T[], total: number, pageNo: number): Page<T> {
  return { items, total, page: pageNo, pageSize: 100, totalPages: Math.ceil(total / 100) };
}

function player(id: number): PlayerAdmin {
  return {
    id,
    name: `球员${id}`,
    jersey: id,
    position: 1,
    skill: 3,
    type: 1,
    userId: id,
    phoneMasked: null,
    status: 1,
    admin: false,
    roles: [],
    createdAt: null,
    wechatBound: false,
  };
}

function signupRow(playerId: number): ActivitySignupRow {
  return {
    id: playerId,
    activityId: 1,
    playerId,
    playerName: `球员${playerId}`,
    playerNo: playerId,
    avatarUrl: null,
    withFamily: false,
    familyNote: null,
    status: 0,
    statusLabel: 'CONFIRMED',
    signedUpAt: '2030-12-01T10:00:00+08:00',
  };
}

describe('collectAllPages', () => {
  it('读取到 total 为止，不截断 100 条', async () => {
    const fetchPage = vi
      .fn()
      .mockResolvedValueOnce(page(Array.from({ length: 100 }, (_, i) => i), 150, 1))
      .mockResolvedValueOnce(page(Array.from({ length: 50 }, (_, i) => 100 + i), 150, 2));
    await expect(collectAllPages(fetchPage)).resolves.toHaveLength(150);
    expect(fetchPage).toHaveBeenCalledTimes(2);
    expect(fetchPage).toHaveBeenLastCalledWith(2, 100);
  });

  it('空列表只请求一次', async () => {
    const fetchPage = vi.fn().mockResolvedValue(page([], 0, 1));
    await expect(collectAllPages(fetchPage)).resolves.toEqual([]);
    expect(fetchPage).toHaveBeenCalledTimes(1);
  });
});

describe('pickSignupCandidates', () => {
  it('排除已报名球员', () => {
    expect(pickSignupCandidates([player(1), player(2), player(3)], new Set([2])).map((p) => p.id))
      .toEqual([1, 3]);
  });
});

describe('loadConfirmedPlayerIds', () => {
  it('汇总名单中的球员 ID', async () => {
    const fetchPage = vi.fn().mockResolvedValue(page([signupRow(1), signupRow(2)], 2, 1));
    await expect(loadConfirmedPlayerIds(fetchPage)).resolves.toEqual(new Set([1, 2]));
  });
});

describe('buildAddSignupRequest', () => {
  it('携带家属时保留去空白备注', () => {
    expect(buildAddSignupRequest(7, true, '  带一位家属  ')).toEqual({
      playerId: 7,
      withFamily: true,
      familyNote: '带一位家属',
    });
  });

  it('不携带家属或备注为空时不提交备注', () => {
    expect(buildAddSignupRequest(7, false, '带一位家属')).toEqual({
      playerId: 7,
      withFamily: false,
    });
    expect(buildAddSignupRequest(7, true, '   ')).toEqual({ playerId: 7, withFamily: true });
  });
});

describe('rosterPageForNewSignup', () => {
  it('按升序名单计算末页', () => {
    expect(rosterPageForNewSignup(0, 10)).toBe(1);
    expect(rosterPageForNewSignup(9, 10)).toBe(1);
    expect(rosterPageForNewSignup(10, 10)).toBe(2);
    expect(rosterPageForNewSignup(11, 10)).toBe(2);
  });
});
