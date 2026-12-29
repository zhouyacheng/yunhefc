// 报名/取消写操作统一入口：首页、我的、比赛详情三页共用（CONTEXT「写操作 outcome」）。
// 只接收领域输入，返回 WriteOutcome；setData、忙闲标记与确认弹窗时机由页面负责，弹窗文案在此收敛。
// 签到、状态修改与事件录入复用同一协议类型，留在 pages/match-detail/actions.ts。
// 小程序不引共享包（ADR 0003）：本 module 为本地实现，靠 Vitest 锁定口径。
import type { Attendance } from '../types/api';
import { errorMessage, shouldRefreshAfterConflict } from './api-errors';
import { cancelMyRegistration, signupMatch } from './api-client';
import { invalidate } from './invalidation';
import { REGISTRATION_STATUS, promotionText } from './registration';

/** 写操作成功后要写入页面的字段；页面其余 data 字段不由写操作触碰。 */
export type WritePatch = {
  actionMessage?: string;
  attendance?: Attendance;
  attendanceText?: string;
  statusOpen?: boolean;
  eventFormOpen?: boolean;
};

/**
 * 写操作结果。成功时页面重载详情；失败时仅当服务端数据已变化才重载，
 * 事件更新冲突还要在重载后按 id 重取版本。
 */
export type WriteOutcome =
  | {
      ok: true;
      patch: WritePatch;
      /** 轻提示；空串表示不提示。 */
      toast: string;
    }
  | {
      ok: false;
      /** 失败文案。 */
      error: string;
      /** 服务端数据已变化，需要静默重载。 */
      reload: boolean;
      /** 重载后要重取版本的事件 id；无则 null。 */
      refreshEventId: number | null;
    };

export function succeeded(patch: WritePatch = {}, toast = ''): WriteOutcome {
  return { ok: true, patch, toast };
}

export function failed(
  error: unknown,
  fallback: string,
  refreshEventId: number | null = null,
): WriteOutcome {
  const reload = shouldRefreshAfterConflict(error);
  return {
    ok: false,
    error: errorMessage(error, fallback),
    reload,
    refreshEventId: reload ? refreshEventId : null,
  };
}

export async function signup(
  matchId: number,
  options: { silent?: boolean } = {},
): Promise<WriteOutcome> {
  try {
    const registration = await signupMatch(matchId);
    invalidate('my-registrations');
    const toast = options.silent
      ? ''
      : registration.status === REGISTRATION_STATUS.WAITLISTED
        ? '已加入候补'
        : '报名成功';
    return succeeded({}, toast);
  } catch (error) {
    return failed(error, '报名失败，请稍后重试');
  }
}

export interface CancelInput {
  matchId: number;
  /** 取消前的报名状态，用于区分“取消报名/取消候补”。 */
  cancelledStatus: number | null;
}

export async function cancel(input: CancelInput): Promise<WriteOutcome> {
  try {
    const result = await cancelMyRegistration(input.matchId);
    invalidate('my-registrations');
    return succeeded({ actionMessage: promotionText(result, null, input.cancelledStatus) });
  } catch (error) {
    return failed(error, '取消报名失败，请稍后重试');
  }
}

/** 取消确认弹窗：三页统一文案；是否弹、何时弹由页面决定。 */
export function confirmCancel(title: string): Promise<boolean> {
  return new Promise((resolve) => {
    wx.showModal({
      title,
      content: '确认取消本次报名？',
      success: (result) => resolve(result.confirm),
      fail: () => resolve(false),
    });
  });
}
