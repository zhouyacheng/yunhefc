import type {
  ActivitySignupCreateRequest,
  ActivitySignupRow,
  Page,
  PlayerAdmin,
} from '@yunhefc/shared';

const PAGE_SIZE = 100;

/** 逐页读取直到 total，避免候选球员或已报名集合只取前 100 条。 */
export async function collectAllPages<T>(
  fetchPage: (page: number, pageSize: number) => Promise<Page<T>>,
): Promise<T[]> {
  const items: T[] = [];
  let page = 1;
  for (;;) {
    const result = await fetchPage(page, PAGE_SIZE);
    items.push(...result.items);
    if (result.items.length < PAGE_SIZE || items.length >= result.total) {
      return items;
    }
    page += 1;
  }
}

/** 已报名球员不再进入候选；后端仍会兜底 40916。 */
export function pickSignupCandidates(
  players: PlayerAdmin[],
  confirmedPlayerIds: ReadonlySet<number>,
): PlayerAdmin[] {
  return players.filter((player) => !confirmedPlayerIds.has(player.id));
}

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
