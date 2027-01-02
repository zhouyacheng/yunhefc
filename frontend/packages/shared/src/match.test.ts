import { describe, expect, it } from 'vitest';

import {
  capacityDefaults,
  DEFAULT_CAPACITY_DEFAULTS,
  groupingStrategyText,
  matchCreationMethodText,
  matchScoreLine,
  matchScoreValue,
  matchStatusCommandOptions,
  savedGroupingOf,
  seasonMatchText,
  SYSTEM_MATCH_CREATED_BY,
} from './index';

describe('capacityDefaults', () => {
  it('maps SET-01 registration limits to the create form', () => {
    expect(capacityDefaults({ maxPlayers: 12, maxGuests: 3, maxWaitlist: 1 })).toEqual({
      capacity: 12,
      guestCapacity: 3,
      waitlistCapacity: 1,
    });
  });

  it('falls back to 30/4/2 when settings are unavailable', () => {
    expect(capacityDefaults(null)).toEqual(DEFAULT_CAPACITY_DEFAULTS);
    expect(capacityDefaults(undefined)).toEqual(DEFAULT_CAPACITY_DEFAULTS);
  });

  it('returns a fresh object so callers cannot mutate the shared default', () => {
    const defaults = capacityDefaults(null);
    defaults.capacity = 99;
    expect(DEFAULT_CAPACITY_DEFAULTS.capacity).toBe(30);
  });
});

describe('matchStatusCommandOptions', () => {
  const ALL = [0, 1, 2, 3, 4, 5, 6];

  it('lists all seven targets with labels', () => {
    const options = matchStatusCommandOptions({
      currentStatus: 0,
      canEditAny: true,
      canChangeStatus: true,
    });
    expect(options.map((option) => option.status)).toEqual(ALL);
    expect(options.map((option) => option.label)).toEqual([
      '报名中',
      '报名截止',
      '已锁定',
      '进行中',
      '已结束',
      '已延期',
      '已取消',
    ]);
  });

  it('keeps 0–4 enabled from every source status', () => {
    for (const currentStatus of ALL) {
      const options = matchStatusCommandOptions({
        currentStatus,
        canEditAny: true,
        canChangeStatus: true,
      });
      for (const status of [0, 1, 2, 3, 4]) {
        expect(options[status]?.disabled, `current=${currentStatus} target=${status}`).toBe(false);
      }
    }
  });

  it('requires match:edit:any for postponing', () => {
    const withoutEdit = matchStatusCommandOptions({
      currentStatus: 0,
      canEditAny: false,
      canChangeStatus: true,
    });
    expect(withoutEdit[5]).toMatchObject({ disabled: true, reason: '需要编辑比赛权限' });

    const withEdit = matchStatusCommandOptions({
      currentStatus: 0,
      canEditAny: true,
      canChangeStatus: true,
    });
    expect(withEdit[5]).toMatchObject({ disabled: false, reason: '' });
  });

  it('disables postponing unless the source status is 0–3', () => {
    for (const currentStatus of [0, 1, 2, 3]) {
      expect(
        matchStatusCommandOptions({ currentStatus, canEditAny: true, canChangeStatus: true })[5]
          ?.disabled,
      ).toBe(false);
    }
    for (const currentStatus of [4, 5, 6]) {
      expect(
        matchStatusCommandOptions({ currentStatus, canEditAny: true, canChangeStatus: true })[5],
      ).toMatchObject({ disabled: true, reason: '当前状态不可延期' });
    }
  });

  it('disables cancelling from finished or cancelled status', () => {
    for (const currentStatus of [0, 1, 2, 3, 5]) {
      expect(
        matchStatusCommandOptions({ currentStatus, canEditAny: true, canChangeStatus: true })[6]
          ?.disabled,
      ).toBe(false);
    }
    for (const currentStatus of [4, 6]) {
      expect(
        matchStatusCommandOptions({ currentStatus, canEditAny: true, canChangeStatus: true })[6],
      ).toMatchObject({ disabled: true, reason: '当前状态不可取消' });
    }
  });

  it('requires match:status:any for plain statuses and cancelling', () => {
    const withoutStatus = matchStatusCommandOptions({
      currentStatus: 0,
      canEditAny: true,
      canChangeStatus: false,
    });
    for (const status of [0, 1, 2, 3, 4, 6]) {
      expect(withoutStatus[status]).toMatchObject({
        disabled: true,
        reason: '需要状态管理权限',
      });
    }
    expect(withoutStatus[5]?.disabled).toBe(false);
  });

  it('covers the full current × target matrix', () => {
    for (const currentStatus of ALL) {
      const options = matchStatusCommandOptions({
        currentStatus,
        canEditAny: true,
        canChangeStatus: true,
      });
      for (const target of ALL) {
        const expected =
          target === 5
            ? !(currentStatus >= 0 && currentStatus <= 3)
            : target === 6
              ? currentStatus === 4 || currentStatus === 6
              : false;
        expect(options[target]?.disabled, `current=${currentStatus} target=${target}`).toBe(
          expected,
        );
      }
    }
  });
});

describe('groupingStrategyText', () => {
  it('maps the three strategies and falls back to the server label', () => {
    expect(groupingStrategyText(0)).toBe('按球员星级均衡');
    expect(groupingStrategyText(1)).toBe('按位置均衡');
    expect(groupingStrategyText(2)).toBe('按固定小组');
    expect(groupingStrategyText(9, 'FIXED_GROUPS')).toBe('FIXED_GROUPS');
    expect(groupingStrategyText(null)).toBe('—');
  });
});

describe('seasonMatchText', () => {
  it('renders season and cumulative match numbers', () => {
    expect(seasonMatchText({ season: '2026', seasonMatchNo: 5, totalMatchNo: 5 })).toBe(
      '2026赛季第5场（累计5场）',
    );
  });

  it('returns empty text when the match is unavailable', () => {
    expect(seasonMatchText(null)).toBe('');
    expect(seasonMatchText(undefined)).toBe('');
  });
});

describe('matchCreationMethodText', () => {
  it('marks created_by=0 as the scheduled system creation', () => {
    expect(matchCreationMethodText(SYSTEM_MATCH_CREATED_BY)).toBe('系统自动');
    expect(matchCreationMethodText(7)).toBe('管理员手动');
    expect(matchCreationMethodText(null)).toBe('');
  });
});

describe('matchScoreValue', () => {
  it('renders a spaced score and falls back to VS', () => {
    expect(matchScoreValue({ scoreHome: 1, scoreAway: 0 })).toBe('1 : 0');
    expect(matchScoreValue({ scoreHome: null, scoreAway: null })).toBe('VS');
  });
});

describe('matchScoreLine', () => {
  it('renders both side names and the score', () => {
    expect(
      matchScoreLine({
        homeTeamName: '橙队',
        awayTeamName: '兰队',
        scoreHome: 1,
        scoreAway: 0,
      }),
    ).toBe('橙队 1 : 0 兰队');
    expect(
      matchScoreLine({
        homeTeamName: '云河FC',
        awayTeamName: '对手',
        scoreHome: 2,
        scoreAway: 2,
      }),
    ).toBe('云河FC 2 : 2 对手');
  });

  it('falls back to VS when a score is missing', () => {
    expect(
      matchScoreLine({
        homeTeamName: '橙队',
        awayTeamName: '兰队',
        scoreHome: null,
        scoreAway: null,
      }),
    ).toBe('橙队 VS 兰队');
  });
});

describe('savedGroupingOf', () => {
  const player = {
    playerId: 1,
    name: '甲',
    jersey: 7,
    position: 0,
    finalScore: 3,
    captain: false,
  };

  it('returns saved grouping with at least one side', () => {
    const saved = { savedAt: '2026-01-01T00:00:00', teams: { A: [player], B: [] } };
    expect(savedGroupingOf(saved)).toBe(saved);
  });

  it('hides draft and saved-but-empty groupings', () => {
    expect(savedGroupingOf({ savedAt: null, teams: { A: [player], B: [] } })).toBeNull();
    expect(savedGroupingOf({ savedAt: '2026-01-01T00:00:00', teams: { A: [], B: [] } })).toBeNull();
    expect(savedGroupingOf(null)).toBeNull();
    expect(savedGroupingOf(undefined)).toBeNull();
  });
});
