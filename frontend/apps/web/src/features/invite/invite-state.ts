import {
  INVITE_TYPE,
  activityTypeText,
  formatDateWithYear,
  formatDateTime,
  formatTimeRange,
} from '@yunhefc/shared';

import {
  ACTIVITY_CANCELLED,
  ACTIVITY_FINISHED,
  ACTIVITY_SIGNUP_CLOSED,
} from '../activity/presentation';
import type { InviteLandingView } from './types';

export { INVITE_TYPE };
/** invite_link.status：0-有效；1-已撤销；2-已过期。 */
export const INVITE_STATUS = { ACTIVE: 0, REVOKED: 1, EXPIRED: 2 } as const;

export type InviteLandingState = 'notFound' | 'invalid' | 'team' | 'match' | 'activity' | 'member';

export interface InviteStateInput {
  /** INV-01 响应；null 表示 token 不存在。 */
  invite: InviteLandingView | null;
  /** 已是正式球员（player.type=1），或本次接受邀请成功。 */
  member: boolean;
}

/** 状态判断顺序：失效 → 比赛邀请 → 已是成员 → 可加入。 */
export function inviteLandingState(input: InviteStateInput): InviteLandingState {
  const { invite, member } = input;
  if (!invite) {
    return 'notFound';
  }
  if (invite.status !== INVITE_STATUS.ACTIVE || invite.exhausted) {
    return 'invalid';
  }
  if (invite.type === INVITE_TYPE.MATCH) {
    return 'match';
  }
  if (invite.type === INVITE_TYPE.ACTIVITY) {
    return 'activity';
  }
  return member ? 'member' : 'team';
}

/** 后端 statusLabel 为英文枚举，失效原因统一按 code 输出中文。 */
export function inviteInvalidText(invite: InviteLandingView | null): string {
  if (invite?.status === INVITE_STATUS.EXPIRED) {
    return '该邀请已过期';
  }
  if (invite?.status === INVITE_STATUS.REVOKED) {
    return '该邀请已被撤销';
  }
  if (invite?.exhausted) {
    return '该邀请的使用次数已用完';
  }
  return '该邀请已失效';
}

/** maxUses 为 null 表示不限次数，不能显示「剩余 0 次」。 */
export function remainingUsesText(
  invite: Pick<InviteLandingView, 'maxUses' | 'usedCount' | 'remainingUses'>,
): string {
  if (invite.maxUses === null) {
    return '不限';
  }
  const remaining = invite.remainingUses ?? Math.max(0, invite.maxUses - invite.usedCount);
  return `${remaining} 次`;
}

export interface MatchInviteCapacity {
  confirmedCount: number;
  capacity: number;
  signupDeadline: string;
}

export type MatchInviteHint = 'open' | 'full' | 'closed';

/** 比赛邀请提示：先判报名截止，再判名额已满。 */
export function matchInviteHint(
  detail: MatchInviteCapacity | null,
  now: number,
): MatchInviteHint | null {
  if (!detail) {
    return null;
  }
  const deadline = Date.parse(detail.signupDeadline);
  if (Number.isFinite(deadline) && deadline <= now) {
    return 'closed';
  }
  if (detail.capacity > 0 && detail.confirmedCount >= detail.capacity) {
    return 'full';
  }
  return 'open';
}

export interface InviteActivityFact {
  icon: string;
  label: string;
  value: string;
}

export interface InviteActivityView {
  title: string;
  dateText: string;
  timeRangeText: string;
  typeText: string;
  location: string;
  facts: InviteActivityFact[];
  hintText: string;
}

/** 活动 ID 可能在 `activityId` 或嵌套的 `activity.id`；两处读取统一走这里。 */
export function activityIdOf(
  invite: Pick<InviteLandingView, 'activityId' | 'activity'>,
): number | null {
  return invite.activityId ?? invite.activity?.id ?? null;
}

/** 活动邀请落地：有效邀请展示活动摘要与有效期；活动缺失返回 null。与小程序同口径。 */
export function buildInviteActivityView(
  invite: InviteLandingView,
  now: number = Date.now(),
): InviteActivityView | null {
  const activity = invite.activity;
  if (!activity) {
    return null;
  }
  const typeText = activityTypeText(activity.type);
  const deadline = Date.parse(activity.signupDeadline);
  const closed =
    activity.status === ACTIVITY_SIGNUP_CLOSED ||
    activity.status === ACTIVITY_FINISHED ||
    activity.status === ACTIVITY_CANCELLED ||
    (Number.isFinite(deadline) && deadline <= now);
  const full = activity.capacity > 0 && activity.signupCount >= activity.capacity;
  const hintText =
    activity.status === ACTIVITY_CANCELLED
      ? '活动已取消'
      : activity.status === ACTIVITY_FINISHED
        ? '活动已结束'
        : closed
          ? '报名已截止'
          : full
            ? '名额已满，查看活动详情'
            : '';
  return {
    title: activity.title || '活动',
    dateText: formatDateWithYear(activity.startAt),
    timeRangeText: formatTimeRange(activity.startAt, activity.endAt) || '—',
    typeText,
    location: activity.location || '待定',
    hintText,
    facts: [
      { icon: '🎉', label: '活动类型', value: typeText },
      { icon: '⏰', label: '报名截止', value: formatDateTime(activity.signupDeadline) },
      { icon: '📍', label: '地点', value: activity.location || '待定' },
      { icon: '🎫', label: '人数', value: `${activity.signupCount} / ${activity.capacity}` },
      { icon: '🤝', label: '邀请人', value: invite.inviter?.name ?? '未知' },
      { icon: '⏳', label: '有效期至', value: formatDateTime(invite.expiresAt) },
    ],
  };
}
