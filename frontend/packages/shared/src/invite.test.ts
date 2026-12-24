import { describe, expect, it } from 'vitest';

import type { Invite } from './auth';
import {
  inviteMatchLabel,
  inviteTargetLabel,
  inviteQuotaText,
  inviteStatusMeta,
  inviteTypeText,
  inviteValidityDaysText,
} from './index';

const NOW = Date.parse('2026-11-13T12:00:00Z');

type StatusInput = Pick<Invite, 'status' | 'expiresAt' | 'exhausted'>;

function invite(overrides: Partial<StatusInput> = {}): StatusInput {
  return {
    status: 0,
    expiresAt: '2026-11-20T12:00:00Z',
    exhausted: false,
    ...overrides,
  };
}

function matchFixture(
  overrides: Partial<NonNullable<Invite['match']>> = {},
): NonNullable<Invite['match']> {
  return {
    id: 1005,
    title: '橙队VS兰队',
    season: '2026',
    seasonMatchNo: 52,
    totalMatchNo: 209,
    startAt: '2026-11-20T12:00:00Z',
    endAt: '2026-11-20T14:00:00Z',
    venue: '聚龙足球场',
    status: 0,
    ...overrides,
  };
}

describe('invite display helpers', () => {
  it('maps invite types to Chinese text', () => {
    expect(inviteTypeText(0)).toBe('入队邀请');
    expect(inviteTypeText(1)).toBe('比赛邀请');
    expect(inviteTypeText(2)).toBe('活动邀请');
    expect(inviteTypeText(undefined)).toBe('—');
  });

  it('prefers revoked over every other state', () => {
    expect(inviteStatusMeta(invite({ status: 1, exhausted: true }), NOW)).toEqual({
      text: '已撤销',
      tone: 'info',
    });
  });

  it('treats status 2 or a past expiresAt as expired', () => {
    expect(inviteStatusMeta(invite({ status: 2 }), NOW)).toEqual({
      text: '已过期',
      tone: 'warning',
    });
    expect(inviteStatusMeta(invite({ expiresAt: '2026-11-12T12:00:00Z' }), NOW).text).toBe(
      '已过期',
    );
  });

  it('reports exhausted only after expiry checks', () => {
    expect(inviteStatusMeta(invite({ exhausted: true }), NOW)).toEqual({
      text: '已用尽',
      tone: 'warning',
    });
  });

  it('falls back to active', () => {
    expect(inviteStatusMeta(invite(), NOW)).toEqual({ text: '有效', tone: 'success' });
  });

  it('renders quota with unlimited maxUses', () => {
    expect(inviteQuotaText({ usedCount: 2, maxUses: 5 })).toBe('2 / 5');
    expect(inviteQuotaText({ usedCount: 0, maxUses: null })).toBe('0 / 不限');
  });

  it('composes season ordinal with the match title', () => {
    expect(inviteMatchLabel({ match: matchFixture() })).toBe(
      '2026赛季第52场（累计209场）橙队VS兰队',
    );
  });

  it('falls back to the title when the season is empty', () => {
    expect(inviteMatchLabel({ match: matchFixture({ season: '' }) })).toBe('橙队VS兰队');
  });

  it('renders — for a missing match or title', () => {
    expect(inviteMatchLabel({ match: null })).toBe('—');
    expect(inviteMatchLabel({})).toBe('—');
    expect(inviteMatchLabel({ match: matchFixture({ title: '' }) })).toBe('—');
  });

  it('derives validity days from createdAt and expiresAt', () => {
    expect(
      inviteValidityDaysText({
        createdAt: '2026-11-13T12:00:00Z',
        expiresAt: '2026-11-20T12:00:00Z',
      }),
    ).toBe('7 天');
    expect(
      inviteValidityDaysText({
        createdAt: '2026-11-13T12:00:00.000Z',
        expiresAt: '2026-11-13T12:00:59.999Z',
      }),
    ).toBe('1 天');
    expect(
      inviteValidityDaysText({ createdAt: '2026-11-13T12:00:00Z', expiresAt: 'invalid' }),
    ).toBe('—');
    expect(
      inviteValidityDaysText({
        createdAt: '2026-11-20T12:00:00Z',
        expiresAt: '2026-11-13T12:00:00Z',
      }),
    ).toBe('—');
  });
});


describe('invite target label', () => {
  it('uses the activity title for activity invites', () => {
    expect(
      inviteTargetLabel({
        type: 2,
        match: null,
        activity: {
          id: 9,
          title: '周末聚餐',
          type: 0,
          startAt: '2026-11-28T18:00:00+08:00',
          endAt: null,
          signupDeadline: '2026-11-27T20:00:00+08:00',
          capacity: 50,
          signupCount: 12,
          location: '聚龙足球场',
          status: 0,
        },
      }),
    ).toBe('周末聚餐');
    expect(inviteTargetLabel({ type: 2, match: null, activity: null })).toBe('—');
  });

  it('keeps match labels and team placeholders', () => {
    expect(inviteTargetLabel({ type: 1, match: matchFixture(), activity: null })).toBe(
      '2026赛季第52场（累计209场）橙队VS兰队',
    );
    expect(inviteTargetLabel({ type: 0, match: null, activity: null })).toBe('—');
  });
});
