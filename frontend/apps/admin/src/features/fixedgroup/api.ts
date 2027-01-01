/** FGR-02~08 接口封装（05 §3.21）；页面不直接拼请求。写接口统一带 Idempotency-Key。 */
import { newIdempotencyKey } from '@yunhefc/api-client';
import type {
  FixedGroupAdjustRequest,
  FixedGroupCycleDetail,
  FixedGroupCycleSummary,
  FixedGroupPairings,
  FixedGroupSwapRequest,
  Page,
} from '@yunhefc/shared';

import { api } from '../../api/client';

export interface FixedGroupCycleQuery {
  status?: number;
  quarter?: string;
  page?: number;
  pageSize?: number;
}

/** FGR-02：草稿与历史均返回，按季度倒序。 */
export function listCycles(query: FixedGroupCycleQuery): Promise<Page<FixedGroupCycleSummary>> {
  return api.get<Page<FixedGroupCycleSummary>>('/fixed-groups/cycles', { query: { ...query } });
}

/** FGR-03：统计快照、组、池、warnings、seed 与指纹。 */
export function getCycle(id: number): Promise<FixedGroupCycleDetail> {
  return api.get<FixedGroupCycleDetail>(`/fixed-groups/cycles/${id}`);
}

/** FGR-08：本季度已用组对，按比赛时间倒序。 */
export function listPairings(id: number): Promise<FixedGroupPairings> {
  return api.get<FixedGroupPairings>(`/fixed-groups/cycles/${id}/pairings`);
}

/** FGR-04：缺省下一自然季度；已有草稿须 confirm 覆盖，已公示 40923。 */
export function generateCycle(
  body: {
    quarter?: string;
    confirm?: boolean;
  } = {},
): Promise<FixedGroupCycleDetail> {
  return api.post<FixedGroupCycleDetail>('/fixed-groups/cycles/generate', body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** FGR-05：仅草稿，携带 expectedFingerprint；名单变化 40925。 */
export function adjustCycle(
  id: number,
  body: FixedGroupAdjustRequest,
): Promise<FixedGroupCycleDetail> {
  return api.patch<FixedGroupCycleDetail>(`/fixed-groups/cycles/${id}`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** FGR-06：仅草稿；第二/第三位置未齐不阻断（仅生成提醒），位置不合法 40925；成功后广播通知 17。 */
export function publishCycle(id: number): Promise<FixedGroupCycleDetail> {
  return api.post<FixedGroupCycleDetail>(`/fixed-groups/cycles/${id}/publish`, undefined, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** FGR-07：仅已公示；同组/跨档/机动池 40924；不发通知。 */
export function swapMembers(
  id: number,
  body: FixedGroupSwapRequest,
): Promise<FixedGroupCycleDetail> {
  return api.post<FixedGroupCycleDetail>(`/fixed-groups/cycles/${id}/swaps`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}
