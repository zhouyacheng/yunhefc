import type { Invite } from './auth';
import { seasonMatchText } from './match';

/** invite_link.type：0-入队；1-比赛；2-活动。 */
export const INVITE_TYPE = { TEAM: 0, MATCH: 1, ACTIVITY: 2 } as const;

/** INV-03/INV-05 响应；token 只在 INV-03 创建比赛邀请时一次性返回。 */
export interface InviteCreated {
  inviteUrl: string;
  token?: string;
  expiresAt: string;
}

export type InviteStatusTone = 'success' | 'info' | 'warning';

export interface InviteStatusMeta {
  text: string;
  tone: InviteStatusTone;
}

type InviteDisplayStatus = 'active' | 'revoked' | 'expired' | 'exhausted';

export function inviteTypeText(type: number | null | undefined): string {
  if (type === INVITE_TYPE.TEAM) {
    return '入队邀请';
  }
  if (type === INVITE_TYPE.MATCH) {
    return '比赛邀请';
  }
  return type === INVITE_TYPE.ACTIVITY ? '活动邀请' : '—';
}

/** 撤销 > 过期 > 用尽 > 有效；过期按当前时间重算，避免列表停留期间显示失真。 */
function displayStatus(
  invite: Pick<Invite, 'status' | 'expiresAt' | 'exhausted'>,
  now: number,
): InviteDisplayStatus {
  if (invite.status === 1) {
    return 'revoked';
  }
  const expiresAt = Date.parse(invite.expiresAt);
  if (invite.status === 2 || (!Number.isNaN(expiresAt) && expiresAt < now)) {
    return 'expired';
  }
  return invite.exhausted ? 'exhausted' : 'active';
}

const STATUS_META: Record<InviteDisplayStatus, InviteStatusMeta> = {
  active: { text: '有效', tone: 'success' },
  revoked: { text: '已撤销', tone: 'info' },
  expired: { text: '已过期', tone: 'warning' },
  exhausted: { text: '已用尽', tone: 'warning' },
};

/** 状态文本与标签配色来自同一次判定，避免两处调用出现不一致。 */
export function inviteStatusMeta(
  invite: Pick<Invite, 'status' | 'expiresAt' | 'exhausted'>,
  now: number = Date.now(),
): InviteStatusMeta {
  return STATUS_META[displayStatus(invite, now)];
}

/** maxUses 为 null 表示不限次数，不能显示成「/ 0」。 */
export function inviteQuotaText(invite: Pick<Invite, 'usedCount' | 'maxUses'>): string {
  return `${invite.usedCount} / ${invite.maxUses == null ? '不限' : invite.maxUses}`;
}

/** 有效期天数由创建时间与过期时间推导，兼容时间戳毫秒误差。 */
export function inviteValidityDaysText(
  invite: Pick<Invite, 'createdAt' | 'expiresAt'>,
): string {
  const createdAt = Date.parse(invite.createdAt);
  const expiresAt = Date.parse(invite.expiresAt);
  if (Number.isNaN(createdAt) || Number.isNaN(expiresAt) || expiresAt <= createdAt) {
    return '—';
  }
  return `${Math.max(1, Math.round((expiresAt - createdAt) / 86_400_000))} 天`;
}

/** 关联比赛展示：赛程场次文案 + 比赛标题，如「2026赛季第52场（累计209场）橙队VS兰队」；赛季为空时只显示标题。 */
export function inviteMatchLabel(invite: Pick<Invite, 'match'>): string {
  const match = invite.match;
  if (!match || !match.title) {
    return '—';
  }
  const ordinal = match.season ? seasonMatchText(match) : '';
  return `${ordinal}${match.title}`;
}

/** 关联内容展示：比赛显示赛程场次 + 标题，活动显示活动标题；均缺失显示「—」。 */
export function inviteTargetLabel(
  invite: Pick<Invite, 'type' | 'match' | 'activity'>,
): string {
  if (invite.type === INVITE_TYPE.ACTIVITY) {
    return invite.activity?.title || '—';
  }
  return invite.type === INVITE_TYPE.MATCH ? inviteMatchLabel(invite) : '—';
}
