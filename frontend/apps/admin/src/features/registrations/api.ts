import { newIdempotencyKey } from '@yunhefc/api-client';
import type { Page, PlayerAdmin, Registration, RemovalResult } from '@yunhefc/shared';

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

export function listActiveFormalPlayers(
  page: number,
  pageSize: number,
): Promise<Page<PlayerAdmin>> {
  return api.get<Page<PlayerAdmin>>('/players', {
    query: { type: 1, status: 1, page, pageSize },
  });
}

export function addRegistration(
  matchId: number,
  playerId: number,
): Promise<{ registration: Pick<Registration, 'id' | 'status'> }> {
  return api.post(
    `/matches/${matchId}/registrations`,
    { playerId },
    { idempotencyKey: newIdempotencyKey() },
  );
}
