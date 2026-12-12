import type { AttendanceRow, RegistrationRow } from '@yunhefc/shared';

/** 一键签到目标：已确认报名的正式/外挂球员中尚未记录考勤者；候补与已有记录不参与。 */
export function pickBulkCheckInTargets(
  registrations: RegistrationRow[],
  attendance: AttendanceRow[],
): RegistrationRow[] {
  const recorded = new Set(attendance.map((row) => row.player.id));
  return registrations.filter((row) => row.status === 0 && !recorded.has(row.player.id));
}
