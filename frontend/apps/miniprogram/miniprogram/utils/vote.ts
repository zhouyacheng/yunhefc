// M18 投票：权限门禁、状态文案与列表/详情派生态（05 §3.19、02 MP17）。
// 三态文案镜像 frontend/packages/shared/src/vote.ts；徽标按 C 端三态口径（同 Web presentation.voteBadgeText），
// 不用 B14 的「已结束（自动）」标注；范围分段为小程序本地口径。
// 小程序不依赖 workspace 包，保持同值。服务端仍是权威校验，这里只服务展示与入口可见性。
import type { AuthUser, VoteDetail, VoteOptionView, VoteStatus, VoteSummary } from '../types/api';
import { formatDateTime } from './datetime';
import { hasPermission, isPending, VOTE_VIEW_ANY } from './permissions';

/** C15/MP17 访问态：未登录、待审核、无 vote:view:any（外挂）与正常可见。 */
export type VoteAccessState = 'guest' | 'pending' | 'blocked' | 'ok';

export function voteAccessState(
  user: AuthUser | null | undefined,
  permissions: readonly string[] | null | undefined,
): VoteAccessState {
  if (!user) {
    return 'guest';
  }
  if (isPending(user.status)) {
    return 'pending';
  }
  return hasPermission(permissions, VOTE_VIEW_ANY) ? 'ok' : 'blocked';
}

/** MP07 入口可见性：仅登录的正式球员与管理员（P-175）。 */
export function voteVisible(
  user: AuthUser | null | undefined,
  permissions: readonly string[] | null | undefined,
): boolean {
  return voteAccessState(user, permissions) === 'ok';
}

/** 与 shared/vote.ts 保持一致；服务端 label 是英文枚举名，不可直接展示。 */
export const VOTE_STATUS_TEXT: Readonly<Record<number, string>> = {
  0: '进行中',
  1: '已结束',
  2: '已取消',
};

export function voteStatusText(status: VoteStatus): string {
  return VOTE_STATUS_TEXT[status] ?? '—';
}

/** C 端徽标只用三态文案（02 §5.16/§5.8 与 C15 同口径）；「已结束（自动）」仅 B14 列表使用。 */
export function voteStatusLabel(status: VoteStatus, closed: boolean): string {
  return voteStatusText(status === 0 && closed ? 1 : status);
}

export type VoteStatusTone = 'open' | 'finished' | 'cancelled';

/** 复用既有 status-pill 样式：进行中绿、已结束灰、已取消红。 */
export function voteStatusTone(status: VoteStatus): VoteStatusTone {
  if (status === 0) {
    return 'open';
  }
  return status === 2 ? 'cancelled' : 'finished';
}

/** 进行中但读侧已终态（自动结束未落库）时徽标按已结束展示。 */
export function voteDisplayTone(status: VoteStatus, closed: boolean): VoteStatusTone {
  return status === 0 && closed ? 'finished' : voteStatusTone(status);
}

const VOTE_BALLOT_STATE_TEXT: Readonly<Record<number, string>> = {
  0: '未投',
  1: '已投',
  2: '已撤',
};

/** P-176 本人投票三态。 */
export function voteBallotStateText(state: number): string {
  return VOTE_BALLOT_STATE_TEXT[state] ?? '—';
}

// ---- 范围分段（PQ-15） ----

export type VoteScopeKey = 'ongoing' | 'finished' | 'all';

export const VOTE_SCOPES: ReadonlyArray<{ key: VoteScopeKey; label: string }> = [
  { key: 'ongoing', label: '进行中' },
  { key: 'finished', label: '已结束' },
  { key: 'all', label: '全部' },
];

export const DEFAULT_VOTE_SCOPE: VoteScopeKey = 'ongoing';

export function isVoteScopeKey(value: unknown): value is VoteScopeKey {
  return value === 'ongoing' || value === 'finished' || value === 'all';
}

/** VOT-01 scope：0-进行中（默认）、1-已结束（含已取消）、2-全部。 */
export function voteScopeParam(key: VoteScopeKey): number {
  if (key === 'finished') {
    return 1;
  }
  return key === 'all' ? 2 : 0;
}

// ---- 列表卡 ----

export interface VoteCardView {
  id: number;
  title: string;
  statusText: string;
  statusTone: VoteStatusTone;
  deadlineText: string;
  progressText: string;
  optionCountText: string;
  ballotState: number;
  ballotStateText: string;
  ballotTone: 'open' | 'muted';
}

export function voteChoiceText(maxChoices: number): string {
  return maxChoices === 1 ? '单选' : `最多选 ${maxChoices} 项`;
}

export function buildVoteCard(vote: VoteSummary): VoteCardView {
  return {
    id: vote.id,
    title: vote.title,
    statusText: voteStatusLabel(vote.status, vote.closed),
    statusTone: voteDisplayTone(vote.status, vote.closed),
    deadlineText: `截止 ${formatDateTime(vote.deadlineAt) || '—'}`,
    progressText: `已投 ${vote.votedCount} / 应投 ${vote.eligibleCount}`,
    optionCountText: `${vote.optionCount} 个选项`,
    ballotState: vote.ballotState,
    ballotStateText: voteBallotStateText(vote.ballotState),
    ballotTone: vote.ballotState === 1 ? 'open' : 'muted',
  };
}

// ---- 详情 ----

/** 倒计时：按天/时/分展示剩余，零值单位省略；已过截止返回「已截止」。 */
export function voteCountdownText(deadlineAt: string, now: number): string {
  const deadline = Date.parse(deadlineAt);
  if (Number.isNaN(deadline)) {
    return '';
  }
  const remaining = deadline - now;
  if (remaining <= 0) {
    return '已截止';
  }
  if (remaining < 60_000) {
    return '剩余不足 1 分钟';
  }
  const minutes = Math.floor(remaining / 60_000);
  const days = Math.floor(minutes / 1440);
  const hours = Math.floor((minutes % 1440) / 60);
  const mins = minutes % 60;
  const parts: string[] = [];
  if (days > 0) {
    parts.push(`${days} 天`);
  }
  if (hours > 0) {
    parts.push(`${hours} 小时`);
  }
  if (mins > 0 || parts.length === 0) {
    parts.push(`${mins} 分`);
  }
  return `剩余 ${parts.join(' ')}`;
}

export interface VoteOptionRow {
  id: number;
  label: string;
  imageUrl: string | null;
  votes: number;
  share: number;
  shareText: string;
  selected: boolean;
}

/** 分级可见：只渲染票数、占比与本人选择，无投票人明细。 */
export function buildVoteOptionRows(
  options: readonly VoteOptionView[],
  myChoiceOptionIds: readonly number[],
): VoteOptionRow[] {
  return options.map((option) => ({
    id: option.id,
    label: option.label,
    imageUrl: option.imageUrl,
    votes: option.votes,
    share: option.share,
    shareText: `${option.share}%`,
    selected: myChoiceOptionIds.includes(option.id),
  }));
}

export interface VoteSelectionResult {
  ids: number[];
  error: string;
}

/** 单选点选整批替换（重复点选保持选中）；多选勾选/取消，超限拒绝。 */
export function toggleVoteSelection(
  selected: readonly number[],
  optionId: number,
  maxChoices: number,
): VoteSelectionResult {
  if (maxChoices === 1) {
    return { ids: [optionId], error: '' };
  }
  if (selected.includes(optionId)) {
    return { ids: selected.filter((id) => id !== optionId), error: '' };
  }
  if (selected.length >= maxChoices) {
    return { ids: [...selected], error: `最多选 ${maxChoices} 项` };
  }
  return { ids: [...selected, optionId], error: '' };
}

type VoteActionFields = Pick<VoteDetail, 'status' | 'closed' | 'deadlineAt'>;

/** 本地镜像服务端口径：进行中、读侧未终态且未过截止才可投票/改票/撤票。 */
export function voteActable(vote: VoteActionFields, now: number): boolean {
  return vote.status === 0 && !vote.closed && now < Date.parse(vote.deadlineAt);
}

/** 终态隐藏操作后的占位文案；进行中返回空串。 */
export function voteClosedText(vote: VoteActionFields, now: number): string {
  if (vote.status === 2) {
    return '投票已取消';
  }
  if (vote.status === 1 || vote.closed || now >= Date.parse(vote.deadlineAt)) {
    return '投票已结束';
  }
  return '';
}

export function voteSubmitLabel(vote: Pick<VoteDetail, 'myChoiceOptionIds'>): string {
  return vote.myChoiceOptionIds.length > 0 ? '更新投票' : '提交投票';
}

/** 并列裁定提示只在结束态展示；已取消不展示（02 §5.16）。 */
export function voteTieHintVisible(vote: VoteActionFields, now: number): boolean {
  return vote.status !== 2 && !voteActable(vote, now);
}

export function voteIdFromQuery(value: string | undefined | null): number | null {
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}
