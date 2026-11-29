/** M18 投票（05 §3.19、§4；02 §5.16/§6.16/§5.8）。 */

/** 0-进行中；1-已结束；2-已取消。终态不可重开（P-174）。 */
export type VoteStatus = 0 | 1 | 2;

/** VOT-01/05：列表卡不内联 description 与 options 明细。 */
export interface VoteSummary {
  id: number;
  title: string;
  status: VoteStatus;
  statusLabel: string;
  deadlineAt: string;
  maxChoices: number;
  optionCount: number;
  votedCount: number;
  eligibleCount: number;
  /** status 与 deadline_at 取反派生；进行中但已过截止时展示口径按终态。 */
  closed: boolean;
  balloted: boolean;
  /** P-176 三态：0-未投；1-已投；2-已撤。 */
  ballotState: number;
  ballotStateLabel: string;
}

/** VOT-05 行选项（P-177）：B14 改文字按 id 全量回传 VOT-07 的取数源；不含票数与 share。 */
export interface VoteAdminOption {
  id: number;
  label: string;
  /** 选项原图 15 分钟签名 URL；无图为 null。发布后完全只读，仅作展示。 */
  imageUrl: string | null;
}

/** VOT-05：B 端列表另附创建人、乐观锁版本与改文字取数源 description/options（P-177）。 */
export interface VoteAdminSummary extends VoteSummary {
  createdBy: number;
  createdByName: string;
  createdAt: string;
  version: number;
  /** 空描述以空字符串返回（P-136 落库口径）。 */
  description: string;
  options: VoteAdminOption[];
}

export interface VoteOptionView {
  id: number;
  label: string;
  /** 选项原图 15 分钟签名 URL；无图为 null。 */
  imageUrl: string | null;
  votes: number;
  /** 0–100 百分比，一位小数；无票为 0。 */
  share: number;
}

/** VOT-02/06/07/08/09：写响应即最新详情，version 供 VOT-07~10 续乐观锁。 */
export interface VoteDetail {
  id: number;
  title: string;
  description: string;
  status: VoteStatus;
  statusLabel: string;
  deadlineAt: string;
  maxChoices: number;
  optionCount: number;
  votedCount: number;
  eligibleCount: number;
  closed: boolean;
  myChoiceOptionIds: number[];
  options: VoteOptionView[];
  version: number;
  createdAt: string;
}

/** VOT-11 实名明细行；已注销账号姓名返回「已注销」。 */
export interface VoteBallotRow {
  userId: number;
  userName: string;
  jersey: number | null;
  choiceOptionIds: number[];
  choiceLabels: string[];
  lastVotedAt: string;
}

/** VOT-12 选项图上传结果。 */
export interface VoteImageView {
  objectKey: string;
  signedUrl: string;
}

/** 三端共用的展示文案；服务端 statusLabel 是英文枚举名，不可直接展示。 */
export const VOTE_STATUS_TEXT: Readonly<Record<number, string>> = {
  0: '进行中',
  1: '已结束',
  2: '已取消',
};

export function voteStatusText(status: VoteStatus): string {
  return VOTE_STATUS_TEXT[status] ?? '—';
}

/** 进行中但已过截止（读侧 closed 兜底、自动终态任务未落库）时的标注文案。 */
export function voteStatusLabel(status: VoteStatus, closed: boolean): string {
  if (status === 0 && closed) {
    return '已结束（自动）';
  }
  return voteStatusText(status);
}

export function voteStatusTone(status: VoteStatus): 'primary' | 'success' | 'danger' | 'info' {
  if (status === 0) {
    return 'primary';
  }
  if (status === 1) {
    return 'success';
  }
  return status === 2 ? 'danger' : 'info';
}

/** 05 VOT-06：标题 1–64、描述 ≤500、选项 2–10、选项文字 1–64。 */
export const VOTE_TITLE_MAX_LENGTH = 64;
export const VOTE_DESCRIPTION_MAX_LENGTH = 500;
export const VOTE_OPTION_LABEL_MAX_LENGTH = 64;
export const VOTE_OPTION_MIN_COUNT = 2;
export const VOTE_OPTION_MAX_COUNT = 10;
/** VOT-12：每选项 ≤1 图，单张 ≤5 MiB，仅 JPEG/PNG/WebP。 */
export const VOTE_IMAGE_MAX_BYTES = 5 * 1024 * 1024;

export const VOTE_IMAGE_TYPE_ERROR = '仅支持 JPG/PNG/WebP';
export const VOTE_IMAGE_SIZE_ERROR = '图片不能超过 5MB';
export const VOTE_IMAGE_UPLOAD_ERROR = '上传失败，请稍后重试';

const ACCEPTED_VOTE_IMAGE_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);

/** VOT-05 状态筛选选项（含已取消，只读留痕可见）。 */
export const VOTE_STATUS_OPTIONS: ReadonlyArray<{ value: VoteStatus; label: string }> = [
  { value: 0, label: '进行中' },
  { value: 1, label: '已结束' },
  { value: 2, label: '已取消' },
];

/** 选项图本地校验；返回错误文案或 null。 */
export function validateVoteImage(file: { type: string; size: number }): string | null {
  if (!ACCEPTED_VOTE_IMAGE_TYPES.has(file.type)) {
    return VOTE_IMAGE_TYPE_ERROR;
  }
  if (file.size > VOTE_IMAGE_MAX_BYTES) {
    return VOTE_IMAGE_SIZE_ERROR;
  }
  return null;
}
