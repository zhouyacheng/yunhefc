import type { InviteCreated } from '../types/api';
import { errorMessage } from './api-errors';
import type { InvitePayload } from './invite';

/** MP04 比赛邀请与 MP11 活动邀请共用的底部面板状态字段。 */
export interface InviteShareData {
  inviteOpen: boolean;
  inviteBusy: boolean;
  inviteCreated: InviteCreated | null;
  inviteError: string;
}

export function initialInviteShareData(): InviteShareData {
  return { inviteOpen: false, inviteBusy: false, inviteCreated: null, inviteError: '' };
}

interface InviteSharePage {
  data: InviteShareData;
  setData(patch: Record<string, unknown>): void;
}

export function openInviteSheet(page: InviteSharePage): void {
  page.setData({ inviteOpen: true, inviteError: '' });
}

export function closeInviteSheet(page: InviteSharePage): void {
  if (page.data.inviteBusy) {
    return;
  }
  page.setData({ inviteOpen: false, inviteError: '' });
}

export async function submitInviteSheet(
  page: InviteSharePage,
  event: WechatMiniprogram.CustomEvent,
  create: (payload: InvitePayload) => Promise<InviteCreated>,
  fallbackError: string,
  onCreated?: (created: InviteCreated) => void,
): Promise<void> {
  if (page.data.inviteBusy) {
    return;
  }
  const payload = event.detail as InvitePayload;
  page.setData({ inviteBusy: true, inviteError: '' });
  try {
    const created = await create(payload);
    page.setData({ inviteCreated: created });
    onCreated?.(created);
  } catch (error) {
    page.setData({ inviteError: errorMessage(error, fallbackError) });
  } finally {
    page.setData({ inviteBusy: false });
  }
}
