/** B14 表单纯逻辑（02 §6.16、05 §3.19 VOT-06/07/08）；页面与单测共用。 */
import { ERROR_CODES, isApiError } from '@yunhefc/api-client';
import type { VoteAdminSummary } from '@yunhefc/shared';
import {
  VOTE_DESCRIPTION_MAX_LENGTH,
  VOTE_OPTION_LABEL_MAX_LENGTH,
  VOTE_OPTION_MAX_COUNT,
  VOTE_OPTION_MIN_COUNT,
  VOTE_STATUS_TEXT,
  VOTE_TITLE_MAX_LENGTH,
  voteStatusLabel,
  voteStatusText,
  voteStatusTone,
} from '@yunhefc/shared';

export { VOTE_STATUS_TEXT, voteStatusLabel, voteStatusText, voteStatusTone };

/** 列表状态筛选（值走字符串以支持清空；'' 表示不筛选）。 */
export const VOTE_STATUS_OPTIONS: ReadonlyArray<{ value: string; text: string }> = [
  { value: '0', text: voteStatusText(0) },
  { value: '1', text: voteStatusText(1) },
  { value: '2', text: voteStatusText(2) },
];

export interface VoteOptionForm {
  /** 编辑（VOT-07）时为既有选项 id；创建时为 null。发布后选项不可增删。 */
  id: number | null;
  label: string;
  /** VOT-12 上传返回的对象键；发布后不可换/补/删。 */
  imageObjectKey: string | null;
  /** 预览 URL：上传返回的签名 URL 或本地 blob。 */
  previewUrl: string | null;
}

export interface VoteFormState {
  title: string;
  description: string;
  /** picker 本地墙钟 Date，提交前经 fromPickerDate 转真实时刻。 */
  deadlineAt: Date | null;
  maxChoices: number;
  options: VoteOptionForm[];
}

export type VoteFormErrorField = 'title' | 'description' | 'deadlineAt' | 'maxChoices' | 'options';

export function newVoteOption(): VoteOptionForm {
  return { id: null, label: '', imageObjectKey: null, previewUrl: null };
}

export function emptyVoteForm(): VoteFormState {
  return {
    title: '',
    description: '',
    deadlineAt: null,
    maxChoices: 1,
    options: [newVoteOption(), newVoteOption()],
  };
}

/** 进行中 = 未取消且未到截止；读侧 closed 兜底后仍进行中的行才可写。 */
export function voteRowOpen(row: Pick<VoteAdminSummary, 'status' | 'closed'>): boolean {
  return row.status === 0 && !row.closed;
}

/** 字段级校验；键名与 05 VOT-06 的 40001 details 字段一致。 */
export function voteFormErrors(
  form: VoteFormState,
  now: Date,
  mode: 'create' | 'edit',
): Partial<Record<VoteFormErrorField, string>> {
  const errors: Partial<Record<VoteFormErrorField, string>> = {};
  const title = form.title.trim();
  if (!title) {
    errors.title = '请输入标题';
  } else if (title.length > VOTE_TITLE_MAX_LENGTH) {
    errors.title = `标题不能超过 ${VOTE_TITLE_MAX_LENGTH} 字`;
  }
  if (form.description.trim().length > VOTE_DESCRIPTION_MAX_LENGTH) {
    errors.description = `描述不能超过 ${VOTE_DESCRIPTION_MAX_LENGTH} 字`;
  }
  const options = form.options;
  if (options.length < VOTE_OPTION_MIN_COUNT) {
    errors.options = `选项至少 ${VOTE_OPTION_MIN_COUNT} 个`;
  } else if (options.length > VOTE_OPTION_MAX_COUNT) {
    errors.options = `选项最多 ${VOTE_OPTION_MAX_COUNT} 个`;
  } else if (options.some((option) => !option.label.trim())) {
    errors.options = '请填写全部选项文字';
  } else if (options.some((option) => option.label.trim().length > VOTE_OPTION_LABEL_MAX_LENGTH)) {
    errors.options = `选项文字不能超过 ${VOTE_OPTION_LABEL_MAX_LENGTH} 字`;
  }
  if (mode === 'create') {
    if (!form.deadlineAt) {
      errors.deadlineAt = '请选择截止时间';
    } else if (form.deadlineAt.getTime() <= now.getTime()) {
      errors.deadlineAt = '截止时间必须晚于当前时间';
    }
    if (options.length >= VOTE_OPTION_MIN_COUNT) {
      if (form.maxChoices < 1) {
        errors.maxChoices = '最多可选数不能小于 1';
      } else if (form.maxChoices > options.length) {
        errors.maxChoices = `最多可选数不能大于选项数（${options.length}）`;
      }
    }
  }
  return errors;
}

/** 汇总为一条展示文案（按表单字段顺序取首个）。 */
export function voteFormError(
  form: VoteFormState,
  now: Date,
  mode: 'create' | 'edit',
): string | null {
  const errors = voteFormErrors(form, now, mode);
  const order: VoteFormErrorField[] = ['title', 'description', 'options', 'maxChoices', 'deadlineAt'];
  for (const field of order) {
    if (errors[field]) {
      return errors[field] as string;
    }
  }
  return null;
}

/** 40001 的 data.details 字段级映射；非 40001 返回空。 */
export function voteFieldErrors(caught: unknown): Record<string, string> {
  if (!isApiError(caught) || caught.code !== ERROR_CODES.VALIDATION_FAILED) {
    return {};
  }
  const details = (caught.data as { details?: unknown } | undefined)?.details;
  if (!details || typeof details !== 'object' || Array.isArray(details)) {
    return {};
  }
  const mapped: Record<string, string> = {};
  for (const [field, message] of Object.entries(details as Record<string, unknown>)) {
    if (typeof message === 'string') {
      mapped[field] = message;
    }
  }
  return mapped;
}

/** VOT-06 请求体；空描述以 null 提交（服务端落空字符串），选项图仅带 objectKey。 */
export function buildVoteCreatePayload(form: VoteFormState): {
  title: string;
  description: string | null;
  deadlineAt: string;
  maxChoices: number;
  options: { label: string; imageObjectKey?: string }[];
} {
  return {
    title: form.title.trim(),
    description: form.description.trim() || null,
    deadlineAt: (form.deadlineAt as Date).toISOString(),
    maxChoices: form.maxChoices,
    options: form.options.map((option) => ({
      label: option.label.trim(),
      ...(option.imageObjectKey ? { imageObjectKey: option.imageObjectKey } : {}),
    })),
  };
}

/** VOT-07 请求体：选项按 id 全量给出、只改 label（05 VOT-07）。 */
export function buildVoteTextUpdatePayload(
  form: VoteFormState,
  version: number,
): {
  title: string;
  description: string;
  options: { id: number; label: string }[];
  version: number;
} {
  return {
    title: form.title.trim(),
    description: form.description.trim(),
    options: form.options.map((option) => ({
      id: option.id as number,
      label: option.label.trim(),
    })),
    version,
  };
}
