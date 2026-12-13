/** B18 表单纯逻辑（02 §6.20、05 §3.23 MSC-03/04）；页面与单测共用。 */
import type { MessageAdminSummary } from '@yunhefc/shared';
import {
  MESSAGE_CONTENT_MAX,
  MESSAGE_STATUS_TEXT,
  MESSAGE_TITLE_MAX,
} from '@yunhefc/shared';

export const MESSAGE_STATUS_OPTIONS: ReadonlyArray<{ value: number; label: string }> = [
  { value: 0, label: MESSAGE_STATUS_TEXT[0] ?? '草稿' },
  { value: 1, label: MESSAGE_STATUS_TEXT[1] ?? '已发布' },
  { value: 2, label: MESSAGE_STATUS_TEXT[2] ?? '已下架' },
];

export interface MessageFormState {
  title: string;
  content: string;
  status: number;
}

export type MessageFormErrorField = 'title' | 'content' | 'status';

export function emptyMessageForm(): MessageFormState {
  return { title: '', content: '', status: 0 };
}

export function messageFormOf(row: MessageAdminSummary): MessageFormState {
  return { title: row.title, content: row.content, status: row.status };
}

/** 字段级校验；键名与 05 MSC-03/04 的 40001 details 字段一致。 */
export function messageFormErrors(
  form: MessageFormState,
  mode: 'create' | 'edit',
  originalStatus = 0,
): Partial<Record<MessageFormErrorField, string>> {
  const errors: Partial<Record<MessageFormErrorField, string>> = {};
  const title = form.title.trim();
  const content = form.content.trim();
  if (!title) {
    errors.title = '请输入消息标题';
  } else if (title.length > MESSAGE_TITLE_MAX) {
    errors.title = `标题不能超过 ${MESSAGE_TITLE_MAX} 字`;
  }
  if (!content) {
    errors.content = '请输入消息正文';
  } else if (content.length > MESSAGE_CONTENT_MAX) {
    errors.content = `正文不能超过 ${MESSAGE_CONTENT_MAX} 字`;
  }
  const allowed =
    mode === 'create'
      ? [0, 1]
      : originalStatus === 0
        ? [0, 1]
        : originalStatus === 1
          ? [1, 2]
          : [2, 1];
  if (!allowed.includes(form.status)) {
    errors.status =
      mode === 'create' ? '新建只能保存为草稿或直接发布' : '当前状态不支持该流转';
  }
  return errors;
}

export function createMessageBody(form: MessageFormState) {
  return {
    title: form.title.trim(),
    content: form.content.trim(),
    status: form.status,
  };
}

/** 编辑只提交变化；状态未变时省略，避免已下架消息被同状态 PATCH 拒绝。 */
export function updateMessageBody(form: MessageFormState, originalStatus: number) {
  return {
    title: form.title.trim(),
    content: form.content.trim(),
    ...(form.status === originalStatus ? {} : { status: form.status }),
  };
}
