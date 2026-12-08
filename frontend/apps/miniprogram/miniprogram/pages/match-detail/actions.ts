// MP04 写操作：签到、比赛状态修改与事件录入（报名/取消已收拢到 utils/registration-writes.ts，协议类型同源）。
// 只接收领域输入，返回页面指令（patch/toast/error/reload）；setData、弹层与忙闲标记仍由页面负责。
// WriteOutcome 协议与报名/取消共用同一类型（CONTEXT「写操作 outcome」）。
import type { EventCreate, MatchEvent } from '../../types/api';
import {
  changeMatchStatus,
  checkInMatch,
  createMatchEvent,
  deleteMatchEvent,
  updateMatchEvent,
} from '../../utils/api-client';
import { failed, succeeded, type WriteOutcome } from '../../utils/registration-writes';
import { MATCH_STATUS_TEXT, attendanceText } from '../../utils/presentation';

export type { WriteOutcome, WritePatch } from '../../utils/registration-writes';

export async function checkIn(matchId: number): Promise<WriteOutcome> {
  try {
    const attendance = await checkInMatch(matchId);
    return succeeded({ attendance, attendanceText: attendanceText(attendance) }, '签到成功');
  } catch (error) {
    return failed(error, '签到失败，请稍后重试');
  }
}

export interface StatusChange {
  matchId: number;
  /** 详情当前版本，作为乐观锁。 */
  version: number;
  status: number;
  reason?: string;
  startAt?: string;
  endAt?: string;
}

export async function changeStatus(input: StatusChange): Promise<WriteOutcome> {
  const { matchId, version, status, reason, startAt, endAt } = input;
  try {
    await changeMatchStatus(matchId, {
      status,
      version,
      manualStatus: true,
      reason,
      startAt,
      endAt,
    });
    return succeeded({ statusOpen: false }, `状态已改为${MATCH_STATUS_TEXT[status] ?? ''}`);
  } catch (error) {
    return failed(error, '状态修改失败，请稍后重试');
  }
}

export interface EventSave {
  matchId: number;
  payload: EventCreate;
  /** 编辑时为事件 id，新建为 null。 */
  eventId: number | null;
  /** 编辑时为事件版本，新建为 null。 */
  version: number | null;
}

export async function saveEvent(input: EventSave): Promise<WriteOutcome> {
  const { matchId, payload, eventId, version } = input;
  try {
    if (eventId !== null && version !== null) {
      await updateMatchEvent(eventId, { ...payload, version });
    } else {
      await createMatchEvent(matchId, payload);
    }
    return succeeded({ eventFormOpen: false }, '事件已保存');
  } catch (error) {
    return failed(error, '事件保存失败，请稍后重试', eventId);
  }
}

export async function deleteEvent(event: MatchEvent): Promise<WriteOutcome> {
  try {
    await deleteMatchEvent(event.id, event.version);
    return succeeded({}, '事件已删除');
  } catch (error) {
    return failed(error, '事件删除失败，请稍后重试', event.id);
  }
}

/** 冲突重载后按 id 取事件的最新版本；事件已被删除时返回 null。 */
export function refreshedEventVersion(
  events: readonly MatchEvent[],
  eventId: number,
): number | null {
  return events.find((item) => item.id === eventId)?.version ?? null;
}
