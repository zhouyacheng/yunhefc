import { describe, expect, it } from 'vitest';

import type { FixedGroupCycleDetail, FixedGroupMember } from './fixedgroup';
import {
  fixedGroupLabels,
  fixedGroupMemberLabel,
  fixedGroupMembersMissingPositions,
  fixedGroupName,
  fixedGroupRateText,
  fixedGroupStatusText,
  fixedGroupStatusTone,
  hasCompleteFixedGroupPositions,
} from './fixedgroup';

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

describe('fixed group display helpers', () => {
  it('maps status codes with labels and tags', () => {
    expect(fixedGroupStatusText(0)).toBe('草稿');
    expect(fixedGroupStatusText(1)).toBe('已公示');
    expect(fixedGroupStatusText(9)).toBe('—');
    expect(fixedGroupStatusTone(0)).toBe('info');
    expect(fixedGroupStatusTone(1)).toBe('success');
  });

  it('derives Chinese group names from group numbers', () => {
    expect(fixedGroupName(1)).toBe('一组');
    expect(fixedGroupName(8)).toBe('八组');
    expect(fixedGroupName(9)).toBe('9组');
    expect(fixedGroupLabels([1, 5])).toBe('一组、五组');
    expect(fixedGroupLabels([])).toBe('');
  });

  it('formats member labels and rates', () => {
    expect(fixedGroupMemberLabel({ name: '张伟', jersey: 7 })).toBe('张伟（7号）');
    expect(fixedGroupMemberLabel({ name: '张伟', jersey: null })).toBe('张伟');
    expect(fixedGroupRateText(0.8571)).toBe('85.7%');
    expect(fixedGroupRateText(0)).toBe('0.0%');
    expect(fixedGroupRateText(null)).toBe('—');
    expect(fixedGroupRateText(undefined)).toBe('—');
  });
});

describe('three-position completeness', () => {
  it('requires all three positions and no duplicates', () => {
    expect(hasCompleteFixedGroupPositions(member({}))).toBe(true);
    expect(hasCompleteFixedGroupPositions(member({ thirdPosition: null }))).toBe(false);
    expect(hasCompleteFixedGroupPositions(member({ secondaryPosition: null }))).toBe(false);
    expect(hasCompleteFixedGroupPositions(member({ thirdPosition: 1 }))).toBe(false);
  });

  it('lists only fixed-group members missing positions, ordered by rank', () => {
    const detail = {
      groups: [
        {
          id: 1,
          groupNo: 1,
          name: '一组',
          members: [
            member({ playerId: 2, name: '李强', rankNo: 2, thirdPosition: null }),
            member({ playerId: 1, name: '张伟', rankNo: 1 }),
          ],
        },
        {
          id: 2,
          groupNo: 2,
          name: '二组',
          members: [member({ playerId: 3, name: '王磊', rankNo: 3, secondaryPosition: null })],
        },
      ],
      pool: [member({ playerId: 9, name: '机动', rankNo: 9, thirdPosition: null })],
    } as unknown as Pick<FixedGroupCycleDetail, 'groups'>;
    expect(fixedGroupMembersMissingPositions(detail).map((row) => row.playerId)).toEqual([2, 3]);
  });
});
