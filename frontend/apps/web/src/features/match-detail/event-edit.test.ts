import type { MatchEvent } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { type EventEditGateInput, eventDeleteAllowed, eventEditAllowed } from './event-edit';

function event(overrides: Partial<MatchEvent> = {}): MatchEvent {
  return {
    id: 1,
    type: 0,
    team: 0,
    player: { id: 11, name: '球员' },
    minute: 10,
    half: 0,
    penalty: false,
    updatedAt: '2026-12-08T00:00:00+08:00',
    version: 1,
    ...overrides,
  } as MatchEvent;
}

const own: EventEditGateInput = {
  closed: false,
  hasEditAny: false,
  hasEditOwn: true,
  ownPlayerId: 11,
  windowOpen: true,
};

describe('eventEditAllowed', () => {
  it('lets players edit only their own non-substitution events inside the window', () => {
    expect(eventEditAllowed(event(), own)).toBe(true);
    expect(eventEditAllowed(event(), { ...own, ownPlayerId: 12 })).toBe(false);
    expect(eventEditAllowed(event({ type: 2 }), own)).toBe(false);
    expect(eventEditAllowed(event(), { ...own, hasEditOwn: false })).toBe(false);
    expect(eventEditAllowed(event(), { ...own, windowOpen: false })).toBe(false);
  });

  it('lets edit-any holders edit any event without the window', () => {
    const any: EventEditGateInput = {
      closed: false,
      hasEditAny: true,
      hasEditOwn: false,
      ownPlayerId: 12,
      windowOpen: false,
    };
    expect(eventEditAllowed(event(), any)).toBe(true);
    expect(eventEditAllowed(event({ type: 2 }), any)).toBe(true);
  });

  it('refuses on cancelled or postponed matches even for edit-any holders', () => {
    expect(eventEditAllowed(event(), { ...own, closed: true })).toBe(false);
    expect(eventEditAllowed(event({ type: 2 }), { ...own, hasEditAny: true, closed: true })).toBe(
      false,
    );
  });
});

describe('eventDeleteAllowed', () => {
  it('lets delete-any holders delete on open matches', () => {
    expect(eventDeleteAllowed({ closed: false, hasDeleteAny: true })).toBe(true);
  });

  it('refuses without the permission or on closed matches', () => {
    expect(eventDeleteAllowed({ closed: false, hasDeleteAny: false })).toBe(false);
    expect(eventDeleteAllowed({ closed: true, hasDeleteAny: true })).toBe(false);
  });
});
