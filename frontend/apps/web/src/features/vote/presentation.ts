import type { VoteStatus } from '@yunhefc/shared';
import { voteStatusText } from '@yunhefc/shared';

/** VOT-01 分页白名单（默认 10）。 */
export const VOTE_PAGE_SIZE_OPTIONS = [10, 20, 50, 100] as const;

/** VOT-01 scope：0-进行中（默认）、1-已结束（含已取消）、2-全部。 */
export type VoteScope = 0 | 1 | 2;

export const VOTE_SCOPE_OPTIONS: ReadonlyArray<{ value: VoteScope; label: string }> = [
  { value: 0, label: '进行中' },
  { value: 1, label: '已结束' },
  { value: 2, label: '全部' },
];

export function voteScopeFromQuery(value: unknown): VoteScope {
  const raw = Array.isArray(value) ? value[0] : value;
  const parsed = Number(raw);
  return parsed === 1 || parsed === 2 ? parsed : 0;
}

/** P-178 状态筛选（按有效状态）；空字符串表示不筛选。 */
export type VoteStatusFilter = '' | VoteStatus;

export const VOTE_STATUS_FILTER_OPTIONS: ReadonlyArray<{
  value: VoteStatusFilter;
  label: string;
}> = [
  { value: '', label: '全部' },
  { value: 0, label: '进行中' },
  { value: 1, label: '已结束' },
  { value: 2, label: '已取消' },
];

export function voteStatusFilterOf(value: unknown): VoteStatusFilter {
  const raw = Array.isArray(value) ? value[0] : value;
  // 空串表示「全部」；不能直接 Number('')（结果为 0，会被误判为进行中）。
  if (raw === '' || raw === undefined || raw === null) {
    return '';
  }
  const parsed = Number(raw);
  return parsed === 0 || parsed === 1 || parsed === 2 ? (parsed as VoteStatus) : '';
}

/** 读侧 closed 兜底：进行中但已过截止按已结束展示（自动终态任务可能未落库）。 */
export function effectiveVoteStatus(status: VoteStatus, closed: boolean): VoteStatus {
  return status === 0 && closed ? 1 : status;
}

/** C 端徽标只用三态文案；「已结束（自动）」是 B14 列表口径，不在 C 端展示。 */
export function voteBadgeText(status: VoteStatus, closed: boolean): string {
  return voteStatusText(effectiveVoteStatus(status, closed));
}

/** C 端徽标底色沿用全站 status-tag 语义：进行中绿、已结束靛、已取消灰（同活动列表）。 */
export type VoteStatusTone = 'open' | 'finished' | 'cancelled';

export function voteBadgeTone(status: VoteStatus, closed: boolean): VoteStatusTone {
  const effective = effectiveVoteStatus(status, closed);
  if (effective === 0) {
    return 'open';
  }
  return effective === 1 ? 'finished' : 'cancelled';
}

/** P-176 三态展示；服务端 ballotStateLabel 是英文枚举名，不可直接展示。 */
export function ballotStateText(ballotState: number): string {
  if (ballotState === 1) {
    return '已投';
  }
  return ballotState === 2 ? '已撤' : '未投';
}

/** VOT-03/04 窗口：仅进行中、未过截止且读侧未派生终态。 */
export function canBallot(
  vote: { status: VoteStatus; closed: boolean; deadlineAt: string },
  now: number,
): boolean {
  return vote.status === 0 && !vote.closed && new Date(vote.deadlineAt).getTime() > now;
}

/** 进行中倒计时文案；已过截止返回 null，由调用方刷新详情取 closed 兜底。 */
export function voteCountdownText(deadlineAt: string, now: number): string | null {
  const remaining = new Date(deadlineAt).getTime() - now;
  if (remaining <= 0) {
    return null;
  }
  const totalSeconds = Math.floor(remaining / 1000);
  const days = Math.floor(totalSeconds / 86_400);
  const hours = Math.floor((totalSeconds % 86_400) / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  if (days > 0) {
    return `${days} 天 ${hours} 小时 ${minutes} 分`;
  }
  if (hours > 0) {
    return `${hours} 小时 ${minutes} 分 ${seconds} 秒`;
  }
  return `${minutes} 分 ${seconds} 秒`;
}

/** 终态只读提示：已结束附并列裁定口径（02 §5.16）；已取消只读留痕。 */
export function closedNotice(status: VoteStatus, closed: boolean): string | null {
  const effective = effectiveVoteStatus(status, closed);
  if (effective === 0) {
    return null;
  }
  return effective === 1
    ? '投票已结束，不可再投票、改票或撤票；并列结果由管理员裁定。'
    : '投票已取消，不可再投票、改票或撤票。';
}

export interface BallotPickResult {
  picked: number[];
  error: string | null;
}

/** 单选点选即替换；多选勾选/取消，超上限拒绝并给出提示文案。 */
export function toggleBallotOption(
  picked: number[],
  optionId: number,
  maxChoices: number,
): BallotPickResult {
  if (maxChoices === 1) {
    return { picked: [optionId], error: null };
  }
  if (picked.includes(optionId)) {
    return { picked: picked.filter((id) => id !== optionId), error: null };
  }
  if (picked.length >= maxChoices) {
    return { picked, error: `最多选 ${maxChoices} 项` };
  }
  return { picked: [...picked, optionId], error: null };
}

export function ballotSubmitError(picked: number[]): string | null {
  return picked.length === 0 ? '请至少选择 1 个选项' : null;
}

export function voteChoiceText(maxChoices: number): string {
  return maxChoices === 1 ? '单选' : `最多选 ${maxChoices} 项`;
}
