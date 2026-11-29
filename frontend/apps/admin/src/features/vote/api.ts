/** VOT-05~12 接口封装（05 §3.19）；页面不直接拼请求。写接口统一带 Idempotency-Key（VOT-12 除外）。 */
import { newIdempotencyKey } from '@yunhefc/api-client';
import type {
  Page,
  VoteAdminSummary,
  VoteBallotRow,
  VoteDetail,
  VoteImageView,
} from '@yunhefc/shared';

import { api } from '../../api/client';

export interface VoteAdminListQuery {
  status?: number;
  page?: number;
  pageSize?: number;
}

/** VOT-05：含已取消（只读留痕），按创建时间倒序。 */
export function listVotes(query: VoteAdminListQuery): Promise<Page<VoteAdminSummary>> {
  return api.get<Page<VoteAdminSummary>>('/votes', { query: { ...query } });
}

/** VOT-06：创建即进行中并向全体可见者广播通知 15。 */
export function createVote(body: {
  title: string;
  description?: string | null;
  deadlineAt: string;
  maxChoices: number;
  options: { label: string; imageObjectKey?: string }[];
}): Promise<VoteDetail> {
  return api.post<VoteDetail>('/votes', body, { idempotencyKey: newIdempotencyKey() });
}

/** VOT-07：仅进行中；选项按 id 全量给出、只改 label。 */
export function updateVoteText(
  id: number,
  body: {
    title?: string;
    description?: string;
    options: { id: number; label: string }[];
    version: number;
  },
): Promise<VoteDetail> {
  return api.patch<VoteDetail>(`/votes/${id}`, body, { idempotencyKey: newIdempotencyKey() });
}

/** VOT-08：仅进行中，可提前或推后，新值须晚于当前。 */
export function updateVoteDeadline(
  id: number,
  body: { deadlineAt: string; version: number },
): Promise<VoteDetail> {
  return api.patch<VoteDetail>(`/votes/${id}/deadline`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** VOT-09：取消并广播通知 16；取消后只读、不可重开。 */
export function cancelVote(id: number, body: { version: number }): Promise<VoteDetail> {
  return api.post<VoteDetail>(`/votes/${id}/cancel`, body, { idempotencyKey: newIdempotencyKey() });
}

/** VOT-10：任意状态可伪删除，连带伪删选项与选择。 */
export function deleteVote(id: number, body: { version: number }): Promise<{ deleted: boolean }> {
  return api.delete<{ deleted: boolean }>(`/votes/${id}`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** VOT-11：实名明细分页，默认按最近投票时间倒序。 */
export function listBallots(
  id: number,
  page: number,
  pageSize: number,
): Promise<Page<VoteBallotRow>> {
  return api.get<Page<VoteBallotRow>>(`/votes/${id}/ballots`, { query: { page, pageSize } });
}

/** VOT-12：multipart 选项图上传；不用幂等键，由前端上传按钮防重（05 §2.6）。 */
export function uploadVoteImage(file: File): Promise<VoteImageView> {
  const body = new FormData();
  body.append('file', file);
  return api.postForm<VoteImageView>('/votes/images', body);
}
