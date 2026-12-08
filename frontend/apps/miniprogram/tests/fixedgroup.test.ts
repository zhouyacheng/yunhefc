import { describe, expect, it } from 'vitest';

import type { AuthUser, FixedGroupMember, FixedGroupPublic } from '../miniprogram/types/api';
import {
  buildFixedGroupBoard,
  fixedGroupAccessState,
  fixedGroupVisible,
} from '../miniprogram/utils/fixedgroup';

function user(status: number): AuthUser {
  return {
    id: 2,
    name: '张伟',
    phoneMasked: '139****0002',
    status,
    statusLabel: status === 0 ? 'PENDING' : 'ACTIVE',
    roles: ['PLAYER'],
    createdAt: '2026-01-01T00:00:00+08:00',
    wechatBound: true,
  };
}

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
  ],
  pool: [member({ playerId: 9, name: '机动', rankNo: 9 })],
};

describe('fixedGroupAccessState', () => {
  it('requires a logged-in, non-pending account with fixedgroup:view:any', () => {
    expect(fixedGroupAccessState(null, ['fixedgroup:view:any'])).toBe('guest');
    expect(fixedGroupAccessState(user(0), ['fixedgroup:view:any'])).toBe('pending');
    expect(fixedGroupAccessState(user(1), ['vote:view:any'])).toBe('blocked');
    expect(fixedGroupAccessState(user(1), ['fixedgroup:view:any'])).toBe('ok');
  });

  it('shares the visibility rule with the MP05 entry', () => {
    expect(fixedGroupVisible(null, ['fixedgroup:view:any'])).toBe(false);
    expect(fixedGroupVisible(user(0), ['fixedgroup:view:any'])).toBe(false);
    expect(fixedGroupVisible(user(1), ['fixedgroup:view:any'])).toBe(true);
    expect(fixedGroupVisible(user(1), [])).toBe(false);
  });
});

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
    expect(board.windowText).toBe('—');
    expect(board.publishedText).toBe('—');
    expect(board.groups).toEqual([]);
    expect(board.pool).toEqual([]);
  });

  it('renders quarter meta, coverage and member stats', () => {
    const board = buildFixedGroupBoard(published);

    expect(board.hasPublished).toBe(true);
    expect(board.quarterText).toBe('2027Q1');
    expect(board.windowText).toBe('2026-09-01 至 2026-12-15');
    expect(board.publishedText).toBe('2026/12/15 10:00');

    const group = board.groups[0]!;
    expect(group.coverageText).toBe('覆盖 后卫 · 前锋');
    expect(group.gapText).toBe('缺少中场');
    expect(group.members[0]).toMatchObject({
      name: '张伟',
      jerseyText: '#7',
      positionText: '后卫',
      attendanceText: '80.0%',
      winRateText: '50.0%',
      goalsAssistsText: '5',
    });
    expect(group.members[0]!.stars).toHaveLength(5);
    expect(group.members[1]).toMatchObject({
      jerseyText: '—',
      positionText: '前锋',
      winRateText: '—',
    });
    expect(board.pool.map((row) => row.name)).toEqual(['机动']);
    expect(board.poolCountText).toBe('1 人');
  });
});
