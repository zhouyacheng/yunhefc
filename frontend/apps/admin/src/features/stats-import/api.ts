/** B19 历史排行榜导入数据接口封装（05 §3.14 STA-04~07）；页面不直接拼请求。写接口统一带 Idempotency-Key。 */
import { newIdempotencyKey } from '@yunhefc/api-client';
import type {
  Page,
  StatsImportAdminSummary,
  StatsImportDeleteResult,
} from '@yunhefc/shared';

import { api, publicApi } from '../../api/client';

export interface StatsImportListQuery {
  season?: string;
  source?: string;
  keyword?: string;
  page: number;
  pageSize: number;
}

export interface StatsImportPlayerCandidate {
  id: number;
  name: string;
  jersey: number | null;
  position: number;
}

interface TeamPlayersView {
  items: StatsImportPlayerCandidate[];
  total: number;
}

/** 球员候选：复用公开名单 PLR-01（正式且账号 ACTIVE），不依赖 player:view:any。 */
export async function listStatsImportPlayers(): Promise<StatsImportPlayerCandidate[]> {
  const result = await publicApi.get<TeamPlayersView>('/team/players', {
    query: { all: true },
  });
  return result.items;
}

/** STA-04：管理端分页；keyword 匹配球员姓名或旧系统球员 ID。 */
export function listStatsImports(
  query: StatsImportListQuery,
): Promise<Page<StatsImportAdminSummary>> {
  return api.get<Page<StatsImportAdminSummary>>('/stats-imports', {
    query: {
      ...(query.season ? { season: query.season } : {}),
      ...(query.source?.trim() ? { source: query.source.trim() } : {}),
      ...(query.keyword?.trim() ? { keyword: query.keyword.trim() } : {}),
      page: query.page,
      pageSize: query.pageSize,
    },
  });
}

export interface StatsImportCreateBody {
  playerId: number;
  season: string;
  source: string;
  legacyPlayerId: string;
  appearances: number;
  goals: number;
  assists: number;
}

/** STA-05：新增导入基线行。 */
export function createStatsImport(body: StatsImportCreateBody): Promise<StatsImportAdminSummary> {
  return api.post<StatsImportAdminSummary>('/stats-imports', body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

export type StatsImportUpdateBody = Partial<StatsImportCreateBody>;

/** STA-06：部分更新导入基线行。 */
export function updateStatsImport(
  id: number,
  body: StatsImportUpdateBody,
): Promise<StatsImportAdminSummary> {
  return api.patch<StatsImportAdminSummary>(`/stats-imports/${id}`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** STA-07：伪删除导入基线行。 */
export function deleteStatsImport(id: number): Promise<StatsImportDeleteResult> {
  return api.delete<StatsImportDeleteResult>(`/stats-imports/${id}`, undefined, {
    idempotencyKey: newIdempotencyKey(),
  });
}
