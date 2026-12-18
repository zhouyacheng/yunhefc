import { newIdempotencyKey } from '@yunhefc/api-client';
import type { RemovalResult } from '@yunhefc/shared';

import { api } from '../../api/client';

export function removeRegistration(registrationId: number): Promise<RemovalResult> {
  return api.delete<RemovalResult>(`/registrations/${registrationId}`, undefined, {
    idempotencyKey: newIdempotencyKey(),
  });
}

export function removeTempAttendance(
  matchId: number,
  playerId: number,
): Promise<{ removed: boolean }> {
  return api.delete<{ removed: boolean }>(
    `/matches/${matchId}/attendance/${playerId}/temp`,
    undefined,
    { idempotencyKey: newIdempotencyKey() },
  );
}
