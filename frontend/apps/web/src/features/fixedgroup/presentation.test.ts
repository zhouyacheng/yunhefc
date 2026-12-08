import type { FixedGroupMember, FixedGroupPublic } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { buildFixedGroupBoard } from './presentation';

function member(overrides: Partial<FixedGroupMember>): FixedGroupMember {
  return {
    playerId: 1,
    name: '张伟',
    jersey: 7,
    position: 1,
    positionLabel: '后卫',
    secondaryPosition: 2,
    thirdPosition: 3,
    avatarUrl: null,
    rankNo: 1,
    attendancePresent: 8,
    attendanceTotal: 10,
    attendanceRate: 0.8,
    star: 4.25,
    winRate: 0.5,
    goals: 3,
    assists: 2,
    ...overrides,
  };
}

const published: FixedGroupPublic = {
  quarter: '2027Q1',
  publishedAt: '2026-12-15T10:00:00+08:00',
  statsWindow: { start: '2026-09-01', end: '2026-12-15' },
  groups: [
    {
      id: 11,
      groupNo: 1,
      name: '一组',
      members: [
        member({ playerId: 1, name: '张伟', jersey: 7, position: 1, rankNo: 1 }),
        member({
          playerId: 2,
          name: '李强',
          jersey: null,
          position: 3,
          positionLabel: 'FORWARD',
          rankNo: 2,
          winRate: null,
        }),
      ],
    },
    {
      id: 12,
      groupNo: 2,
      name: '二组',
      members: [member({ playerId: 3, name: '王磊', position: 0, positionLabel: '门将' })],
    },
  ],
  pool: [member({ playerId: 9, name: '机动', rankNo: 9 })],
};

describe('buildFixedGroupBoard', () => {
  it('renders the unpublished empty state', () => {
    const board = buildFixedGroupBoard({
      quarter: null,
      publishedAt: null,
      statsWindow: null,
      groups: [],
      pool: [],
    });
    expect(board.hasPublished).toBe(false);
    expect(board.quarterText).toBe('');
    expect(board.windowText).toBe('—');
    expect(board.publishedText).toBe('—');
    expect(board.groups).toEqual([]);
    expect(board.pool).toEqual([]);
  });

  it('renders quarter meta, group cards with coverage and member stats', () => {
    const board = buildFixedGroupBoard(published);

    expect(board.hasPublished).toBe(true);
    expect(board.quarterText).toBe('2027Q1');
    expect(board.windowText).toBe('2026-09-01 至 2026-12-15');
    expect(board.publishedText).toBe('2026/12/15 10:00');
    expect(board.groups.map((group) => group.name)).toEqual(['一组', '二组']);

    const first = board.groups[0]!;
    expect(first.coverage).toEqual({ present: ['后卫', '前锋'], missing: ['中场'] });
    expect(first.gapText).toBe('缺少中场');
    expect(first.members[0]).toEqual({
      playerId: 1,
      name: '张伟',
      jerseyText: '#7',
      positionText: '后卫',
      attendanceText: '80.0%',
      star: 4.25,
      winRateText: '50.0%',
      goalsAssistsText: '5',
    });
    expect(first.members[1]).toMatchObject({
      jerseyText: '—',
      positionText: '前锋',
      winRateText: '—',
    });

    expect(board.groups[1]!.gapText).toBe('缺少后卫、中场、前锋');
    expect(board.pool.map((row) => row.name)).toEqual(['机动']);
    expect(board.poolCountText).toBe('1 人');
  });
});
