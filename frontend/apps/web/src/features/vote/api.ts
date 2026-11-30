/** M18 投票 C 端接口封装（05 §3.19 VOT-01~04）；页面不直接拼请求。 */
import type { Page, VoteDetail, VoteSummary } from '@yunhefc/shared';

import { api } from '../../api/client';
import type { VoteScope, VoteStatusFilter } from './presentation';

export interface VoteListQuery {
  /** 0-进行中（默认）、1-已结束（含已取消）、2-全部。 */
  scope?: VoteScope;
  /** P-178 有效状态：0-进行中、1-已结束（含已过截止）、2-已取消；与 scope 取交集。 */
  status?: VoteStatusFilter;
  /** P-178 按截止时间筛选；month 与 startDate/endDate 互斥。 */
  month?: string;
  startDate?: string;
  endDate?: string;
  page?: number;
  pageSize?: number;
}

/** VOT-01。 */
export function listVotes(query: VoteListQuery): Promise<Page<VoteSummary>> {
  return api.get<Page<VoteSummary>>('/votes', { query: { ...query } });
}

/** VOT-02。 */
export function voteDetail(id: number): Promise<VoteDetail> {
  return api.get<VoteDetail>(`/votes/${id}`);
}

/** VOT-03：目标状态幂等，不使用幂等键；事务内整批替换本人行集。 */
export function submitBallot(id: number, optionIds: number[]): Promise<VoteDetail> {
  return api.put<VoteDetail>(`/votes/${id}/ballot`, { optionIds });
}

/** VOT-04：状态幂等，不使用幂等键；本人无有效票时幂等返回。 */
export function withdrawBallot(id: number): Promise<{ withdrawn: boolean }> {
  return api.delete<{ withdrawn: boolean }>(`/votes/${id}/ballot`);
}
