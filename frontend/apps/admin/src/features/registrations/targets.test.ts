import type { AttendanceRow, RegistrationRow } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { pickBulkCheckInTargets } from './targets';

function registration(
  id: number,
  type: number,
  status: number,
): RegistrationRow {
  return {
    id,
    player: { id, name: `球员${id}`, position: 0, skill: 3 },
    type,
    status,
    registeredAt: '2026-12-01 10:00:00',
  };
}

function attendance(playerId: number, status: number): AttendanceRow {
  return {
    id: playerId,
    player: { id: playerId, name: `球员${playerId}`, position: 0 },
    status,
    source: 1,
    recordedAt: '2026-12-12 12:00:00',
  };
}

describe('pickBulkCheckInTargets', () => {
  it('仅选出未记录考勤的确认报名正式/外挂球员', () => {
    const registrations = [
      registration(1, 1, 0), // 正式确认，未记录 → 选中
      registration(2, 0, 0), // 外挂确认，未记录 → 选中
      registration(3, 1, 0), // 正式确认，已有缺勤 → 不选中
      registration(4, 1, 1), // 正式候补 → 不选中
    ];
    const rows = pickBulkCheckInTargets(registrations, [attendance(3, 1)]);

    expect(rows.map((row) => row.id)).toEqual([1, 2]);
  });

  it('已有考勤记录（含正常）时不重复选中', () => {
    const registrations = [registration(1, 1, 0), registration(2, 0, 0)];

    expect(
      pickBulkCheckInTargets(registrations, [attendance(1, 0), attendance(2, 0)]),
    ).toEqual([]);
  });
});
