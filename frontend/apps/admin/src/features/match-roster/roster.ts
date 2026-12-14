import { PLAYER_TYPE, REGISTRATION_STATUS, type RegistrationRow } from '@yunhefc/shared';

/** 已确认在前、候补在后，各自保持接口报名时间顺序。 */
export function orderRosterRows(
  confirmed: RegistrationRow[],
  waitlist: RegistrationRow[],
): RegistrationRow[] {
  return [...confirmed, ...waitlist];
}

export interface RosterSummary {
  formal: number;
  guest: number;
  waitlist: number;
}

/** 按名单行统计正式/外挂已确认与候补人数，与抽屉内实际展示保持一致。 */
export function rosterSummary(rows: RegistrationRow[]): RosterSummary {
  const summary: RosterSummary = { formal: 0, guest: 0, waitlist: 0 };
  for (const row of rows) {
    if (row.status === REGISTRATION_STATUS.WAITLISTED) {
      summary.waitlist += 1;
    } else if (row.type === PLAYER_TYPE.PLAYER) {
      summary.formal += 1;
    } else {
      summary.guest += 1;
    }
  }
  return summary;
}
