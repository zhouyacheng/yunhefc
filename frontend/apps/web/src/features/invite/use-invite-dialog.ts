import { isApiError, newIdempotencyKey } from '@yunhefc/api-client';
import type { InviteCreated } from '@yunhefc/shared';
import { ref } from 'vue';

import { api } from '../../api/client';
import type { InvitePayload } from './invite';

async function copyText(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    // 回退到 execCommand。
  }
  try {
    const textarea = document.createElement('textarea');
    textarea.value = text;
    textarea.style.position = 'fixed';
    textarea.style.opacity = '0';
    document.body.appendChild(textarea);
    textarea.select();
    const copied = document.execCommand('copy');
    document.body.removeChild(textarea);
    return copied;
  } catch {
    return false;
  }
}

/** 比赛邀请（INV-03）与活动邀请（INV-07）共用的弹窗状态、提交与复制逻辑。 */
export function useInviteDialog(fallbackError = '创建邀请失败，请稍后重试') {
  const open = ref(false);
  const submitting = ref(false);
  const result = ref<InviteCreated | null>(null);
  const error = ref('');

  function openDialog(): void {
    result.value = null;
    error.value = '';
    open.value = true;
  }

  function closeDialog(value: boolean): void {
    // 创建请求在途时关闭会丢失只返回一次的 inviteUrl。
    if (submitting.value) {
      return;
    }
    open.value = value;
    if (!value) {
      result.value = null;
      error.value = '';
    }
  }

  async function submit(path: string, payload: InvitePayload): Promise<void> {
    if (submitting.value) {
      return;
    }
    submitting.value = true;
    error.value = '';
    try {
      result.value = await api.post<InviteCreated>(path, payload, {
        idempotencyKey: newIdempotencyKey(),
      });
    } catch (caught) {
      error.value = isApiError(caught) ? caught.message : fallbackError;
    } finally {
      submitting.value = false;
    }
  }

  async function copy(url: string): Promise<void> {
    const copied = await copyText(url);
    error.value = copied ? '' : '复制失败，请手动选中链接复制';
  }

  return { open, submitting, result, error, openDialog, closeDialog, submit, copy };
}
