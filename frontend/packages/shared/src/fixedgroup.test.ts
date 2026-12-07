import { describe, expect, it } from 'vitest';

import type { FixedGroupCycleDetail, FixedGroupFill, FixedGroupMember } from './fixedgroup';
import {
  fixedGroupFillReasonText,
  fixedGroupFillText,
  fixedGroupGapText,
  fixedGroupGoalsAssists,
  fixedGroupLabels,
  fixedGroupMemberLabel,
  fixedGroupMembersMissingPositions,
  fixedGroupName,
  fixedGroupOutfieldCoverage,
  fixedGroupQuarterOf,
  fixedGroupRateText,
  fixedGroupSideText,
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
    expect(fixedGroupMemberLabel({ name: '张伟', jersey: 7 })).toBe('张伟 #7');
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

describe('grouping display helpers', () => {
  it('names A/B side fixed groups', () => {
    expect(
      fixedGroupSideText('A', [
        { id: 1, groupNo: 1, name: '一组' },
        { id: 5, groupNo: 5, name: '五组' },
      ]),
    ).toBe('A = 一组 + 五组');
    expect(fixedGroupSideText('B', [])).toBe('');
  });

  it('describes auto-fill sources', () => {
    const fill: FixedGroupFill = {
      playerId: 9,
      name: '张三',
      position: 3,
      positionLabel: '前锋',
      groupNo: 'B',
      reason: 'POSITION_MATCH',
    };
    expect(fixedGroupFillReasonText('POSITION_MATCH')).toBe('位置补位');
    expect(fixedGroupFillReasonText('LEAST_FILLED')).toBe('较少补入');
    expect(fixedGroupFillReasonText('OTHER')).toBe('OTHER');
    expect(fixedGroupFillText(fill)).toBe('B：张三（前锋 · 位置补位）');
    expect(fixedGroupFillText({ ...fill, positionLabel: null })).toBe('B：张三（— · 位置补位）');
  });

  it('computes outfield coverage and gap text', () => {
    const coverage = fixedGroupOutfieldCoverage([
      member({ position: 1 }),
      member({ position: 3 }),
      member({ position: 0 }),
    ]);
    expect(coverage).toEqual({ present: ['后卫', '前锋'], missing: ['中场'] });
    expect(fixedGroupGapText(coverage)).toBe('缺少中场');
    expect(fixedGroupGapText({ present: ['后卫', '中场', '前锋'], missing: [] })).toBe('');
  });

  it('sums goals and assists as one stat', () => {
    expect(fixedGroupGoalsAssists({ goals: 3, assists: 2 })).toBe(5);
  });

  it('derives the natural quarter from a match start date', () => {
    expect(fixedGroupQuarterOf('2027-01-15T19:00:00')).toBe('2027Q1');
    expect(fixedGroupQuarterOf('2027-03-31')).toBe('2027Q1');
    expect(fixedGroupQuarterOf('2027-04-01')).toBe('2027Q2');
    expect(fixedGroupQuarterOf('2026-12-31T00:00:00')).toBe('2026Q4');
    expect(fixedGroupQuarterOf(null)).toBeNull();
    expect(fixedGroupQuarterOf(undefined)).toBeNull();
    expect(fixedGroupQuarterOf('')).toBeNull();
    expect(fixedGroupQuarterOf('bad')).toBeNull();
    expect(fixedGroupQuarterOf('2027-13-01')).toBeNull();
  });
});
