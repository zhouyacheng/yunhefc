import type { RegistrationRow } from '@yunhefc/shared';
import { REGISTRATION_STATUS } from '@yunhefc/shared';

/** 仅已确认与候补占用补录候选；已取消与已移除可重新补录。 */
export function activeRegistrationPlayerIds(
  rows: ReadonlyArray<Pick<RegistrationRow, 'player' | 'status'>>,
): Set<number> {
  return new Set(
    rows
      .filter(
        (row) =>
          row.status === REGISTRATION_STATUS.CONFIRMED ||
          row.status === REGISTRATION_STATUS.WAITLISTED,
      )
      .map((row) => row.player.id),
  );
}
