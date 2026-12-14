import type {
  ActivitySignupCreateRequest,
  ActivitySignupRow,
  Page,
} from '@yunhefc/shared';

import { collectAllPages } from '../paging/collect-pages';

export async function loadConfirmedPlayerIds(
  fetchRosterPage: (page: number, pageSize: number) => Promise<Page<ActivitySignupRow>>,
): Promise<Set<number>> {
  const rows = await collectAllPages(fetchRosterPage);
  return new Set(rows.map((row) => row.playerId));
}

/** 家属备注仅在携带家属时提交，空白视为无备注。 */
export function buildAddSignupRequest(
  playerId: number,
  withFamily: boolean,
  familyNote: string,
): ActivitySignupCreateRequest {
  const note = withFamily ? familyNote.trim() : '';
  return {
    playerId,
    withFamily,
    ...(note ? { familyNote: note } : {}),
  };
}

/** 名单按报名时间升序，补录行落在末页。 */
export function rosterPageForNewSignup(total: number, pageSize: number): number {
  return Math.max(1, Math.ceil((total + 1) / pageSize));
}
