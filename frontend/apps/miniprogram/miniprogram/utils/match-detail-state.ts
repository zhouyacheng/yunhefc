// MP04 派生状态装配（CONTEXT「派生状态装配」）：
// 比赛详情 + 本人报名 + 会话 + 注入时钟 → 页面 patch 与报名/取消决策；页面只应用结果、不重算规则。
// 门禁布尔一律从 permissions 现派生；纯函数不读时钟，与 utils/registration.ts 决策 module 同构；单测直接打接口。
import type { Attendance, AuthUser, MatchDetail, MatchEvent, Registration } from '../types/api';
import { contentVisible } from './content';
import { eventCreateAllowed, eventEditAllowed } from './event-form';
import { checkInWindowState, eventEditWindowOpen, eventEntryOpen } from './match-window';
import {
  ATTENDANCE_CHECKIN_OWN,
  EVENT_CREATE_OWN,
  EVENT_EDIT_ANY,
  INVITE_CREATE_MATCH,
  INVITE_MANAGE_ANY,
  hasPermission,
} from './permissions';
import {
  REGISTRATION_STATUS,
  registrationDecision,
  type CancelDecision,
  type SignupDecision,
} from './registration';
import { attendanceText, registrationStatusText } from './presentation';

export interface MatchDetailStateInput {
  detail: MatchDetail;
  registration: Registration | null;
  attendance: Attendance | null;
  authenticated: boolean;
  pending: boolean;
  permissions: readonly string[] | null;
  user: AuthUser | null;
  /** player.type：0-外挂；1-正式；null 按外挂处理。 */
  playerType: number | null;
  /** epoch 毫秒，由调用方注入以保持纯函数。 */
  now: number;
}

/** syncWindowState 的派生输出；页面 data 同名直采。 */
export interface MatchDetailStatePatch {
  now: number;
  signup: SignupDecision;
  cancel: CancelDecision;
  hasActiveRegistration: boolean;
  checkInOpen: boolean;
  checkInClosed: boolean;
  checkInHint: string;
  canViewContent: boolean;
  canInvite: boolean;
  canCreateEvent: boolean;
  showEventCreate: boolean;
  eventDisabledReason: string;
  attendanceText: string;
  registrationStatusText: string;
  registrationTone: string;
}

function checkInHintOf(
  registration: Registration | null,
  windowState: 'open' | 'before' | 'after',
  closed: boolean,
): string {
  if (closed) {
    return '比赛已取消或延期，无法签到';
  }
  if (registration?.status !== REGISTRATION_STATUS.CONFIRMED) {
    return '仅确认报名的球员可以签到';
  }
  if (windowState === 'before') {
    return '签到未开始：比赛当天 00:00 开放（且不早于报名截止与锁定）';
  }
  if (windowState === 'after') {
    return '签到已结束：比赛当天 23:59 截止';
  }
  return '签到窗口开放中：比赛当天 00:00 起（不早于报名截止与锁定），至当天 23:59';
}

/** 窗口期派生的唯一装配点：报名/取消决策、签到、邀请与事件门禁。 */
export function deriveMatchDetailState(input: MatchDetailStateInput): MatchDetailStatePatch {
  const { detail, registration, attendance, now, permissions } = input;
  // 门禁布尔一律从 permissions 现派生，不由调用方预消化（单一新鲜度）。
  const canCheckInPerm = hasPermission(permissions, ATTENDANCE_CHECKIN_OWN);
  const canCreatePerm =
    hasPermission(permissions, EVENT_CREATE_OWN) || hasPermission(permissions, EVENT_EDIT_ANY);
  // 待审核不算管理员（与旧 syncWindowState 的 isAdmin 现取口径一致）。
  const isAdmin = !input.pending && hasPermission(permissions, EVENT_EDIT_ANY);
  const closed = detail.status === 5 || detail.status === 6;
  const windowState = checkInWindowState(detail, now);
  const decision = registrationDecision({
    authenticated: input.authenticated,
    pending: input.pending,
    playerType: input.playerType,
    permissions,
    matchStatus: detail.status,
    now,
    signupDeadline: detail.signupDeadline,
    cancelLock: detail.cancelLock,
    queue: detail,
    myRegistration: registration,
  });
  const signup = decision.signup;
  const cancel = decision.cancel;
  const canCreateEvent = eventCreateAllowed({
    matchStatus: detail.status,
    hasCreate: !input.pending && canCreatePerm,
    isAdmin,
    endAt: detail.endAt,
    now,
  });
  const status = registration?.status;
  // 与 Web C03 的 canInvite 同口径：管理员或本场正式报名球员，取消/延期后不再开放。
  const canInvite =
    input.authenticated &&
    !input.pending &&
    !closed &&
    hasPermission(permissions, INVITE_CREATE_MATCH) &&
    (hasPermission(permissions, INVITE_MANAGE_ANY) ||
      (input.playerType === 1 &&
        registration?.type === 1 &&
        status === REGISTRATION_STATUS.CONFIRMED));
  const entryOpen = eventEntryOpen(detail.status);
  const playerWindowOpen = eventEditWindowOpen(detail.endAt, now);
  const showEventCreate = !input.pending && canCreatePerm && !closed;
  // 管理员不受赛后 24h 限制，但仍需解释「未开赛/已取消」；其余禁用原因对所有人显示。
  const eventDisabledReason = !showEventCreate
    ? ''
    : !entryOpen
      ? closed
        ? '已取消/已延期的比赛不可录入事件'
        : '仅进行中或已结束的比赛可录入事件'
      : !isAdmin && !playerWindowOpen
        ? '已超过赛后 24 小时可编辑窗口'
        : '';
  return {
    now,
    signup,
    cancel,
    hasActiveRegistration: signup.kind === 'registered',
    checkInOpen:
      registration?.status === REGISTRATION_STATUS.CONFIRMED &&
      !closed &&
      windowState === 'open' &&
      canCheckInPerm,
    checkInClosed: closed,
    checkInHint: checkInHintOf(registration, windowState, closed),
    canViewContent: contentVisible(input.user, permissions),
    canInvite,
    canCreateEvent,
    showEventCreate,
    eventDisabledReason,
    attendanceText: attendanceText(attendance),
    registrationStatusText:
      status === undefined ? '' : detail.status === 6 ? '已作废' : registrationStatusText(status),
    registrationTone:
      detail.status === 6
        ? 'muted'
        : status === REGISTRATION_STATUS.CONFIRMED
          ? 'open'
          : status === REGISTRATION_STATUS.WAITLISTED
            ? 'postponed'
            : 'muted',
  };
}

/** 事件可编辑门禁的单份装配：事件行渲染与 openEditEvent 共用，now 由调用方注入。 */
export function createEventEditGate(input: {
  matchStatus: number;
  endAt: string;
  ownPlayerId: number | null;
  hasEditOwn: boolean;
  hasEditAny: boolean;
}): (event: MatchEvent, now: number) => boolean {
  return (event, now) =>
    eventEditAllowed(event, {
      ownPlayerId: input.ownPlayerId,
      hasEditOwn: input.hasEditOwn,
      hasEditAny: input.hasEditAny,
      matchStatus: input.matchStatus,
      endAt: input.endAt,
      now,
    });
}
