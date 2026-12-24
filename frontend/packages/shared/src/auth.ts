import type { ActivityStatus, ActivityType } from './activity';
import type { SeasonMatch } from './match';

/** 手机号规则；AUTH-11 与 C 端注册/登录共用。 */
export const PHONE_PATTERN = /^1\d{10}$/;

export const PASSWORD_MIN_LENGTH = 8;
export const PASSWORD_MAX_LENGTH = 64;

/** AUTH-01/03 密码规则：8–64 位且同时包含字母和数字。 */
export function passwordError(password: string): string | null {
  if (password.length < PASSWORD_MIN_LENGTH || password.length > PASSWORD_MAX_LENGTH) {
    return `密码需为 ${PASSWORD_MIN_LENGTH}–${PASSWORD_MAX_LENGTH} 位`;
  }
  if (!/[A-Za-z]/.test(password) || !/\d/.test(password)) {
    return '密码需同时包含字母和数字';
  }
  return null;
}

export interface User {
  id: number;
  name: string;
  phoneMasked: string;
  status: number;
  statusLabel: string;
  roles: string[];
  createdAt: string;
  wechatBound: boolean;
}

export interface Player {
  id: number;
  name: string;
  jersey?: number | null;
  type: number;
  typeLabel?: string;
  position: number;
  positionLabel?: string;
  secondaryPosition?: number | null;
  secondaryPositionLabel?: string | null;
  thirdPosition?: number | null;
  thirdPositionLabel?: string | null;
  region?: string | null;
  remark?: string | null;
  avatarUrl?: string | null;
  skill: number;
}

/** AUTH-04 登录响应。 */
export interface AuthResponse {
  user: User;
  player?: Player;
  permissions: string[];
  csrfToken: string;
}

/** AUTH-18 响应：C→B 一次性交接票据。 */
export interface AdminTicket {
  ticket: string;
  expiresIn: number;
}

/** AUTH-15 登录响应。 */
export interface BLoginResponse {
  user: User;
  permissions: string[];
  csrfToken: string;
}

/** AUTH-10 `GET /c/me`。 */
export interface MeView {
  user: User;
  player: Player;
  roles: string[];
  permissions: string[];
  unreadCount: number;
}

/** AUTH-17 `GET /b/me`。 */
export interface BMeView {
  user: User;
  permissions: string[];
  sections: string[];
}

export interface TeamRef {
  id: number;
  name: string;
  shortName: string;
}

export type InviteType = 0 | 1 | 2;
export type InviteStatus = 0 | 1 | 2;

/** INV-04 的 match 摘要子集；比赛被删除时后端返回 null。 */
export interface InviteMatchSummary extends SeasonMatch {
  id: number;
  title: string;
  startAt: string;
  endAt: string;
  venue: string;
  status: number;
  homeTeamName?: string | null;
  awayTeamName?: string | null;
}

/** INV-04 的 activity 摘要子集；活动软删除后仍返回展示摘要。 */
export interface InviteActivitySummary {
  id: number;
  title: string;
  type: ActivityType;
  typeLabel?: string;
  startAt: string;
  endAt: string | null;
  signupDeadline: string;
  capacity: number;
  signupCount: number;
  location: string;
  status: ActivityStatus;
  statusLabel?: string;
}

export interface Invite {
  id: number;
  type: InviteType;
  typeLabel?: string;
  /** 历史数据或球队缺失时后端可返回 null。 */
  team: TeamRef | null;
  matchId?: number | null;
  match?: InviteMatchSummary | null;
  activityId?: number | null;
  activity?: InviteActivitySummary | null;
  /** 邀请人账号已删除时后端可返回 null。 */
  inviter: UserSummary | null;
  expiresAt: string;
  maxUses?: number | null;
  usedCount: number;
  remainingUses?: number | null;
  status: InviteStatus;
  statusLabel?: string;
  exhausted?: boolean;
  createdAt: string;
}

export interface Role {
  id: number;
  code: string;
  name: string;
  isDefault: boolean;
  permissions: string[];
}

export interface PlayerPublic {
  id: number;
  name: string;
  jersey?: number | null;
  position: number;
  positionLabel?: string;
  secondaryPosition?: number | null;
  secondaryPositionLabel?: string | null;
  thirdPosition?: number | null;
  thirdPositionLabel?: string | null;
  region?: string | null;
  remark?: string | null;
  avatarUrl?: string | null;
  skill: number;
  type: number;
  appearances?: number;
}

export interface PlayerAdmin extends PlayerPublic {
  /** 无账号的球员，账号派生字段同时为 null（见 05 §4 PlayerAdmin）。 */
  userId: number | null;
  phoneMasked: string | null;
  status: number | null;
  statusLabel?: string | null;
  admin: boolean;
  roles: string[];
  createdAt: string | null;
  wechatBound: boolean;
}

export interface PlayerStats {
  playerId: number;
  season: string;
  appearances: number;
  goals: number;
  assists: number;
  updatedAt?: string;
}

export interface TeamStats {
  season: string;
  items: PlayerStats[];
}

export interface UserSummary {
  id: number;
  name: string;
  phoneMasked: string;
  status: number;
  statusLabel: string;
  roles: string[];
  type: number;
  typeLabel: string;
}
