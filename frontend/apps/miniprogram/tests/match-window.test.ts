import { describe, expect, it } from 'vitest';

import {
  checkInWindowState,
  eventEditWindowOpen,
  eventEntryOpen,
} from '../miniprogram/utils/match-window';

describe('checkInWindowState', () => {
  const match = {
    startAt: '2026-11-14T20:00:00+08:00',
    signupDeadline: '2026-11-14T00:00:00+08:00',
    cancelLock: '2026-11-14T01:00:00+08:00',
  };

  it('opens eight hours before kickoff', () => {
    expect(checkInWindowState(match, Date.parse('2026-11-14T11:59:59+08:00'))).toBe('before');
    expect(checkInWindowState(match, Date.parse('2026-11-14T12:00:00+08:00'))).toBe('open');
  });

  it('closes at the end of the Shanghai match day', () => {
    expect(checkInWindowState(match, Date.parse('2026-11-14T23:59:59+08:00'))).toBe('open');
    expect(checkInWindowState(match, Date.parse('2026-11-15T00:00:00+08:00'))).toBe('after');
  });

  it('clamps an early-morning window to signup deadline and lock', () => {
    const early = {
      startAt: '2026-11-15T01:30:00+08:00',
      signupDeadline: '2026-11-15T00:00:00+08:00',
      cancelLock: '2026-11-15T01:00:00+08:00',
    };
    expect(checkInWindowState(early, Date.parse('2026-11-15T00:59:59+08:00'))).toBe('before');
    expect(checkInWindowState(early, Date.parse('2026-11-15T01:00:00+08:00'))).toBe('open');
  });

  it('defers to a signup deadline later than the lock', () => {
    const lateDeadline = {
      startAt: '2026-11-14T20:00:00+08:00',
      signupDeadline: '2026-11-14T13:00:00+08:00',
      cancelLock: '2026-11-14T12:00:00+08:00',
    };
    expect(checkInWindowState(lateDeadline, Date.parse('2026-11-14T12:59:59+08:00'))).toBe(
      'before',
    );
    expect(checkInWindowState(lateDeadline, Date.parse('2026-11-14T13:00:00+08:00'))).toBe('open');
  });

  it('treats invalid kickoff as closed', () => {
    expect(
      checkInWindowState({ startAt: 'not-a-date', signupDeadline: '', cancelLock: '' }, Date.now()),
    ).toBe('after');
  });
});

describe('eventEntryOpen', () => {
  it('allows only in-progress and finished matches', () => {
    for (const status of [3, 4]) {
      expect(eventEntryOpen(status)).toBe(true);
    }
    for (const status of [0, 1, 2, 5, 6]) {
      expect(eventEntryOpen(status)).toBe(false);
    }
  });
});

describe('eventEditWindowOpen', () => {
  const endAt = '2026-11-14T22:00:00+08:00';

  it('stays open through 24 hours after the match', () => {
    expect(eventEditWindowOpen(endAt, Date.parse('2026-11-15T21:59:59+08:00'))).toBe(true);
    expect(eventEditWindowOpen(endAt, Date.parse('2026-11-15T22:00:00+08:00'))).toBe(true);
    expect(eventEditWindowOpen(endAt, Date.parse('2026-11-15T22:00:01+08:00'))).toBe(false);
  });

  it('treats invalid end time as closed', () => {
    expect(eventEditWindowOpen('not-a-date', Date.now())).toBe(false);
  });
});
