import type {
  FixedGroupCycleDetail,
  FixedGroupMember,
  FixedGroupPairing,
  FixedGroupSwapRequest,
} from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import {
  adjustmentError,
  buildAdjustRequest,
  cycleFilterKey,
  draftDirty,
  draftOf,
  movedDraft,
  pairingCounts,
  quarterFilterError,
  swapError,
} from './rules';

function member(
  playerId: number,
  rankNo: number,
  overrides: Partial<FixedGroupMember> = {},
): FixedGroupMember {
  return {
    playerId,
    name: `球员${playerId}`,
    jersey: playerId,
    position: 1,
    positionLabel: '后卫',
    secondaryPosition: 2,
    thirdPosition: 3,
    avatarUrl: null,
    rankNo,
    attendancePresent: 5,
    attendanceTotal: 10,
    attendanceRate: 0.5,
    star: 4,
    winRate: 0.5,
    goals: 1,
    assists: 1,
    ...overrides,
  };
}

/** 周期 A：一组 [1,2,3,4]、二组 [5,6,7,8]、机动池 [9]。 */
function detail(overrides: Partial<FixedGroupCycleDetail> = {}): FixedGroupCycleDetail {
  return {
    id: 1,
    quarter: '2027Q1',
    status: 0,
    statusLabel: 'DRAFT',
    publishedAt: null,
    generatedAt: '2026-12-15T00:00:00+08:00',
    statsWindow: { start: '2026-10-01', end: '2026-12-15' },
    seed: 42,
    rosterFingerprint: 'fp-1',
    warnings: ['一组缺少后卫'],
    groups: [
      {
        id: 11,
        groupNo: 1,
        name: '一组',
        members: [member(4, 4), member(1, 1), member(3, 3), member(2, 2)],
      },
      {
        id: 12,
        groupNo: 2,
        name: '二组',
        members: [member(5, 5), member(6, 6), member(7, 7), member(8, 8)],
      },
    ],
    pool: [member(9, 9)],
    ...overrides,
  };
}

describe('draftOf / draftDirty / movedDraft', () => {
  it('copies detail groups and pool into a draft', () => {
    const draft = draftOf(detail());
    expect(draft.groups.map((group) => group.groupNo)).toEqual([1, 2]);
    expect(draft.groups[0]!.players.map((player) => player.playerId)).toEqual([4, 1, 3, 2]);
    expect(draft.pool.map((player) => player.playerId)).toEqual([9]);
  });

  it('detects dirty assignments and moves players between groups and pool', () => {
    const source = detail();
    const draft = draftOf(source);
    expect(draftDirty(draft, source)).toBe(false);

    const moved = movedDraft(draft, 1, 2);
    expect(moved.groups[0]!.players.map((player) => player.playerId)).toEqual([4, 3, 2]);
    expect(moved.groups[1]!.players.map((player) => player.playerId)).toEqual([1, 5, 6, 7, 8]);
    expect(draftDirty(moved, source)).toBe(true);

    const toPool = movedDraft(moved, 5, null);
    expect(toPool.pool.map((player) => player.playerId)).toEqual([5, 9]);
    expect(toPool.groups[1]!.players.map((player) => player.playerId)).toEqual([1, 6, 7, 8]);
  });

  it('returns the original draft for unknown players or groups', () => {
    const draft = draftOf(detail());
    expect(movedDraft(draft, 99, 1)).toBe(draft);
    expect(movedDraft(draft, 1, 9)).toBe(draft);
  });
});

describe('adjustmentError / buildAdjustRequest', () => {
  it('accepts a full valid draft and builds the FGR-05 payload', () => {
    const source = detail();
    const draft = movedDraft(draftOf(source), 9, 2);
    expect(adjustmentError(draft, source)).toBeNull();
    expect(buildAdjustRequest(draft, source)).toEqual({
      groups: [
        { groupNo: 1, playerIds: [4, 1, 3, 2] },
        { groupNo: 2, playerIds: [5, 6, 7, 8, 9] },
      ],
      pool: [],
      expectedFingerprint: 'fp-1',
    });
  });

  it('rejects wrong group count and non-contiguous numbers', () => {
    const source = detail();
    const draft = draftOf(source);
    expect(adjustmentError({ groups: draft.groups.slice(0, 1), pool: draft.pool }, source)).toBe(
      '组数应为 2 组',
    );
    expect(
      adjustmentError(
        {
          groups: [
            { groupNo: 1, players: draft.groups[0]!.players },
            { groupNo: 3, players: draft.groups[1]!.players },
          ],
          pool: draft.pool,
        },
        source,
      ),
    ).toBe('组号必须为 1–2 连续');
  });

  it('rejects missing coverage, duplicates and unknown players', () => {
    const source = detail();
    const draft = draftOf(source);
    const missing = {
      groups: draft.groups,
      pool: [],
    };
    expect(adjustmentError(missing, source)).toBe('调整方案必须覆盖全部固定小组成员与机动池');

    const duplicated = {
      groups: draft.groups,
      pool: [draft.pool[0]!, draft.pool[0]!],
    };
    expect(adjustmentError(duplicated, source)).toBe('调整方案存在重复球员');

    const unknown = {
      groups: draft.groups,
      pool: [...draft.pool, member(99, 99)],
    };
    expect(adjustmentError(unknown, source)).toBe('调整方案包含未知球员');
  });
});

describe('swapError', () => {
  const request = (overrides: Partial<FixedGroupSwapRequest> = {}): FixedGroupSwapRequest => ({
    outGroupNo: 1,
    outPlayerId: 1,
    inGroupNo: 2,
    inPlayerId: 5,
    ...overrides,
  });

  it('requires a published cycle and different fixed groups', () => {
    expect(swapError(detail(), request())).toBe('仅已公示周期允许等额互换');
    const published = detail({ status: 1 });
    expect(swapError(published, request())).toBeNull();
    expect(swapError(published, request({ inGroupNo: 1, inPlayerId: 2 }))).toBe(
      '互换双方必须来自不同固定组',
    );
    expect(swapError(published, request({ outGroupNo: 5 }))).toBe('请选择有效的固定组');
  });

  it('requires both players to belong to their selected groups (pool rejected)', () => {
    const published = detail({ status: 1 });
    expect(swapError(published, request({ outPlayerId: 9 }))).toBe('换出球员不属于所选固定组');
    expect(swapError(published, request({ inPlayerId: 9 }))).toBe('换入球员不属于所选固定组');
  });
});

describe('cycleFilterKey / quarterFilterError / pairingCounts', () => {
  it('normalizes el-select clear (undefined) and trims the quarter token', () => {
    expect(cycleFilterKey('', '')).toBe('|');
    expect(cycleFilterKey(undefined, ' 2027Q1 ')).toBe('|2027Q1');
    expect(cycleFilterKey('0', '2027Q1')).toBe('0|2027Q1');
    expect(cycleFilterKey('1', '')).toBe('1|');
    expect(cycleFilterKey('9', '')).toBe('|');
  });

  it('accepts empty and YYYYQn, rejects other shapes', () => {
    expect(quarterFilterError('')).toBeNull();
    expect(quarterFilterError('  ')).toBeNull();
    expect(quarterFilterError('2026Q4')).toBeNull();
    expect(quarterFilterError('2026Q5')).toBe('季度格式应为 YYYYQn（如 2026Q4）');
    expect(quarterFilterError('26Q4')).toBe('季度格式应为 YYYYQn（如 2026Q4）');
  });

  it('counts unordered side pairs across matches', () => {
    const pairings: FixedGroupPairing[] = [
      {
        matchId: 1,
        matchTitle: '比赛1',
        startAt: '2026-12-01T10:00:00+08:00',
        sideA: [1, 5],
        sideB: [2, 6],
      },
      {
        matchId: 2,
        matchTitle: '比赛2',
        startAt: '2026-12-02T10:00:00+08:00',
        sideA: [2, 6],
        sideB: [1, 6],
      },
    ];
    expect(pairingCounts(pairings)).toEqual([
      { groupA: 1, groupB: 2, count: 2 },
      { groupA: 1, groupB: 6, count: 2 },
      { groupA: 2, groupB: 5, count: 1 },
      { groupA: 2, groupB: 6, count: 1 },
      { groupA: 5, groupB: 6, count: 1 },
    ]);
  });
});
