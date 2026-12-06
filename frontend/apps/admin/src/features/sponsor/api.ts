/** SPA-02~07 接口封装（05 §3.20）；页面不直接拼请求。写接口统一带 Idempotency-Key（SPA-06 除外）。 */
import { newIdempotencyKey } from '@yunhefc/api-client';
import type {
  SponsorAdminList,
  SponsorAdminSummary,
  SponsorDeleteResult,
  SponsorImageView,
} from '@yunhefc/shared';

import { api } from '../../api/client';

/** SPA-02：全量平铺，按等级 → 组内排序。 */
export function listSponsors(): Promise<SponsorAdminList> {
  return api.get<SponsorAdminList>('/sponsors');
}

export interface SponsorCreateBody {
  name: string;
  tier: number;
  logoObjectKey: string;
  description?: string | null;
}

/** SPA-03：新条目排到所属等级末尾。 */
export function createSponsor(body: SponsorCreateBody): Promise<SponsorAdminSummary> {
  return api.post<SponsorAdminSummary>('/sponsors', body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

export interface SponsorUpdateBody {
  name?: string;
  tier?: number;
  logoObjectKey?: string;
  description?: string | null;
}

/** SPA-04：缺省不修改；description 显式 null/空串清空；改等级排到新等级末尾。 */
export function updateSponsor(
  id: number,
  body: SponsorUpdateBody,
): Promise<SponsorAdminSummary> {
  return api.patch<SponsorAdminSummary>(`/sponsors/${id}`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** SPA-05：伪删除，Logo 对象 best-effort 清理。 */
export function deleteSponsor(id: number): Promise<SponsorDeleteResult> {
  return api.delete<SponsorDeleteResult>(`/sponsors/${id}`, undefined, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** SPA-06：multipart Logo 上传；不用幂等键，由前端上传按钮防重（05 §2.6）。 */
export function uploadSponsorLogo(file: File): Promise<SponsorImageView> {
  const body = new FormData();
  body.append('file', file);
  return api.postForm<SponsorImageView>('/sponsors/images', body);
}

/** SPA-07：同等级相邻交换；边界幂等成功。 */
export function moveSponsor(
  id: number,
  direction: 'up' | 'down',
): Promise<SponsorAdminSummary> {
  return api.patch<SponsorAdminSummary>(`/sponsors/${id}/move`, { direction }, {
    idempotencyKey: newIdempotencyKey(),
  });
}
