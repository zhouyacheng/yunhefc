import type { RegistrationRow } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { orderRosterRows, rosterSummary } from './roster';

function registration(id: number, type: number, status: number): RegistrationRow {
  return {
    id,
    player: { id, name: `球员${id}`, position: 0, skill: 3 },
    type,
    status,
    registeredAt: '2026-12-01 10:00:00',
  };
}

describe('orderRosterRows', () => {
  it('已确认在前、候补在后', () => {
    const confirmed = [registration(1, 1, 0), registration(2, 0, 0)];
    const waitlist = [registration(3, 1, 1)];

    expect(orderRosterRows(confirmed, waitlist).map((row) => row.id)).toEqual([1, 2, 3]);
  });
});

describe('rosterSummary', () => {
  it('区分正式/外挂已确认与候补', () => {
    const rows = [
      registration(1, 1, 0),
      registration(2, 1, 0),
      registration(3, 0, 0),
      registration(4, 1, 1),
    ];

    expect(rosterSummary(rows)).toEqual({ formal: 2, guest: 1, waitlist: 1 });
  });

  it('空名单全为 0', () => {
    expect(rosterSummary([])).toEqual({ formal: 0, guest: 0, waitlist: 0 });
  });
});
