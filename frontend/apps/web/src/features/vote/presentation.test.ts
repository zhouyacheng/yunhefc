import { describe, expect, it } from 'vitest';

import {
  VOTE_PAGE_SIZE_OPTIONS,
  VOTE_SCOPE_OPTIONS,
  ballotStateText,
  ballotSubmitError,
  canBallot,
  closedNotice,
  effectiveVoteStatus,
  toggleBallotOption,
  voteBadgeText,
  voteBadgeTone,
  voteChoiceText,
  voteCountdownText,
  voteScopeFromQuery,
  voteStatusFilterOf,
} from './presentation';

const DEADLINE = '2026-12-02T20:00:00+08:00';
const NOW = new Date('2026-12-01T19:00:00+08:00').getTime();

describe('vote scope', () => {
  it('defaults to ongoing and only accepts 1/2 from the URL', () => {
    expect(voteScopeFromQuery(undefined)).toBe(0);
    expect(voteScopeFromQuery('0')).toBe(0);
    expect(voteScopeFromQuery('1')).toBe(1);
    expect(voteScopeFromQuery(['2'])).toBe(2);
    expect(voteScopeFromQuery('abc')).toBe(0);
    expect(voteScopeFromQuery('9')).toBe(0);
  });

  it('exposes the segmented options and pagination whitelist', () => {
    expect(VOTE_SCOPE_OPTIONS.map((option) => option.label)).toEqual(['进行中', '已结束', '全部']);
    expect([...VOTE_PAGE_SIZE_OPTIONS]).toEqual([10, 20, 50, 100]);
  });

  it('status filter treats empty string as 全部, not 进行中 (P-178)', () => {
    expect(voteStatusFilterOf('')).toBe('');
    expect(voteStatusFilterOf(undefined)).toBe('');
    expect(voteStatusFilterOf('0')).toBe(0);
    expect(voteStatusFilterOf('1')).toBe(1);
    expect(voteStatusFilterOf(['2'])).toBe(2);
    expect(voteStatusFilterOf('9')).toBe('');
  });
});

describe('effectiveVoteStatus', () => {
  it('derives closed for ongoing votes past the deadline (read-side fallback)', () => {
    expect(effectiveVoteStatus(0, true)).toBe(1);
    expect(effectiveVoteStatus(0, false)).toBe(0);
    expect(effectiveVoteStatus(1, true)).toBe(1);
    expect(effectiveVoteStatus(2, false)).toBe(2);
  });

  it('renders C-side badges without the B-side 自动 annotation', () => {
    expect(voteBadgeText(0, true)).toBe('已结束');
    expect(voteBadgeText(0, false)).toBe('进行中');
    expect(voteBadgeText(2, false)).toBe('已取消');
    expect(voteBadgeTone(0, true)).toBe('finished');
    expect(voteBadgeTone(0, false)).toBe('open');
    expect(voteBadgeTone(1, true)).toBe('finished');
    expect(voteBadgeTone(2, false)).toBe('cancelled');
  });
});

describe('ballotStateText', () => {
  it('maps the P-176 three states; server label is an English enum name', () => {
    expect(ballotStateText(0)).toBe('未投');
    expect(ballotStateText(1)).toBe('已投');
    expect(ballotStateText(2)).toBe('已撤');
    expect(ballotStateText(9)).toBe('未投');
  });
});

describe('canBallot', () => {
  const base = { status: 0 as const, closed: false, deadlineAt: DEADLINE };

  it('allows ongoing votes before the deadline only', () => {
    expect(canBallot(base, NOW)).toBe(true);
    expect(canBallot({ ...base, closed: true }, NOW)).toBe(false);
    expect(canBallot({ ...base, status: 1 }, NOW)).toBe(false);
    expect(canBallot({ ...base, status: 2 }, NOW)).toBe(false);
    expect(canBallot(base, new Date(DEADLINE).getTime())).toBe(false);
    expect(canBallot(base, new Date(DEADLINE).getTime() + 1)).toBe(false);
  });
});

describe('voteCountdownText', () => {
  it('formats remaining time by magnitude and returns null past the deadline', () => {
    expect(voteCountdownText(DEADLINE, NOW)).toBe('1 天 1 小时 0 分');
    expect(voteCountdownText(DEADLINE, new Date('2026-12-02T18:30:30+08:00').getTime())).toBe(
      '1 小时 29 分 30 秒',
    );
    expect(voteCountdownText(DEADLINE, new Date('2026-12-02T19:59:05+08:00').getTime())).toBe(
      '0 分 55 秒',
    );
    expect(voteCountdownText(DEADLINE, new Date(DEADLINE).getTime())).toBeNull();
    expect(voteCountdownText(DEADLINE, new Date(DEADLINE).getTime() + 1000)).toBeNull();
  });
});

describe('closedNotice', () => {
  it('shows the tie-break notice for closed votes and a read-only notice for cancelled', () => {
    expect(closedNotice(0, false)).toBeNull();
    expect(closedNotice(0, true)).toContain('并列结果由管理员裁定');
    expect(closedNotice(1, true)).toContain('投票已结束');
    expect(closedNotice(2, false)).toBe('投票已取消，不可再投票、改票或撤票。');
  });
});

describe('toggleBallotOption', () => {
  it('single choice replaces the pick (radio behavior)', () => {
    expect(toggleBallotOption([11], 12, 1)).toEqual({ picked: [12], error: null });
    expect(toggleBallotOption([11], 11, 1)).toEqual({ picked: [11], error: null });
  });

  it('multi choice toggles and caps at maxChoices', () => {
    expect(toggleBallotOption([], 21, 2)).toEqual({ picked: [21], error: null });
    expect(toggleBallotOption([21], 22, 2)).toEqual({ picked: [21, 22], error: null });
    expect(toggleBallotOption([21, 22], 23, 2)).toEqual({
      picked: [21, 22],
      error: '最多选 2 项',
    });
    expect(toggleBallotOption([21, 22], 21, 2)).toEqual({ picked: [22], error: null });
  });
});

describe('ballotSubmitError', () => {
  it('requires at least one option', () => {
    expect(ballotSubmitError([])).toBe('请至少选择 1 个选项');
    expect(ballotSubmitError([11])).toBeNull();
  });
});

describe('voteChoiceText', () => {
  it('describes single vs multi choice', () => {
    expect(voteChoiceText(1)).toBe('单选');
    expect(voteChoiceText(3)).toBe('最多选 3 项');
  });
});
