/**
 * 05 §5.1 权限码目录。后端 `AUTH-10` / `AUTH-17` 返回的 permissions 与 sections 是唯一权威，
 * 前端只用于导航与渲染判断。
 */
const GUEST_ROLE = 'GUEST' as const;
export const ACTIVITY_MANAGE_ANY = 'activity:manage:any' as const;
export const ACTIVITY_SIGNUP_OWN = 'activity:signup:own' as const;
export const ACTIVITY_VIEW_ANY = 'activity:view:any' as const;
export const ATTENDANCE_CHECKIN_OWN = 'attendance:checkin:own' as const;
export const ATTENDANCE_MARK_ANY = 'attendance:mark:any' as const;
export const ATTENDANCE_VIEW_ANY = 'attendance:view:any' as const;
export const AUDIT_VIEW_ANY = 'audit:view:any' as const;
export const CONTENT_CREATE_OWN = 'content:create:own' as const;
export const CONTENT_DELETE_ANY = 'content:delete:any' as const;
export const CONTENT_MANAGE_ANY = 'content:manage:any' as const;
export const CONTENT_VIEW_ANY = 'content:view:any' as const;
export const DASHBOARD_VIEW_ANY = 'dashboard:view:any' as const;
export const EVENT_CREATE_OWN = 'event:create:own' as const;
export const EVENT_DELETE_ANY = 'event:delete:any' as const;
export const EVENT_EDIT_ANY = 'event:edit:any' as const;
export const EVENT_EDIT_OWN = 'event:edit:own' as const;
export const FIXEDGROUP_MANAGE_ANY = 'fixedgroup:manage:any' as const;
export const FIXEDGROUP_VIEW_ANY = 'fixedgroup:view:any' as const;
export const GROUPING_GENERATE_ANY = 'grouping:generate:any' as const;
export const GROUPING_VIEW_ANY = 'grouping:view:any' as const;
export const INVITE_CREATE_MATCH = 'invite:create:match' as const;
export const INVITE_MANAGE_ANY = 'invite:manage:any' as const;
export const JOB_MANAGE_ANY = 'job:manage:any' as const;
export const LEDGER_MANAGE_ANY = 'ledger:manage:any' as const;
export const LEDGER_VIEW_ANY = 'ledger:view:any' as const;
export const LINEUP_EDIT_ANY = 'lineup:edit:any' as const;
export const LINEUP_VIEW_ANY = 'lineup:view:any' as const;
export const MATCH_CREATE_ANY = 'match:create:any' as const;
export const MATCH_EDIT_ANY = 'match:edit:any' as const;
export const MATCH_STATUS_ANY = 'match:status:any' as const;
export const MATCH_VIEW_ANY = 'match:view:any' as const;
export const MESSAGE_MANAGE_ANY = 'message:manage:any' as const;
export const PLAYER_EDIT_ANY = 'player:edit:any' as const;
export const PLAYER_EDIT_OWN = 'player:edit:own' as const;
export const PLAYER_VIEW_ANY = 'player:view:any' as const;
export const REGISTRATION_CREATE_OWN = 'registration:create:own' as const;
export const REGISTRATION_REMOVE_ANY = 'registration:remove:any' as const;
export const ROLE_MANAGE_ANY = 'role:manage:any' as const;
export const ROLE_VIEW_ANY = 'role:view:any' as const;
export const SETTINGS_MANAGE_ANY = 'settings:manage:any' as const;
export const SETTINGS_VIEW_ANY = 'settings:view:any' as const;
export const SPONSOR_MANAGE_ANY = 'sponsor:manage:any' as const;
export const STATS_MANAGE_ANY = 'stats:manage:any' as const;
export const USER_APPROVE_ANY = 'user:approve:any' as const;
export const VOTE_CREATE_ANY = 'vote:create:any' as const;
export const VOTE_MANAGE_ANY = 'vote:manage:any' as const;
export const VOTE_VIEW_ANY = 'vote:view:any' as const;

export const PERMISSIONS = {
  ACTIVITY_MANAGE_ANY,
  ACTIVITY_SIGNUP_OWN,
  ACTIVITY_VIEW_ANY,
  ATTENDANCE_CHECKIN_OWN,
  ATTENDANCE_MARK_ANY,
  ATTENDANCE_VIEW_ANY,
  AUDIT_VIEW_ANY,
  CONTENT_CREATE_OWN,
  CONTENT_DELETE_ANY,
  CONTENT_MANAGE_ANY,
  CONTENT_VIEW_ANY,
  DASHBOARD_VIEW_ANY,
  EVENT_CREATE_OWN,
  EVENT_DELETE_ANY,
  EVENT_EDIT_ANY,
  EVENT_EDIT_OWN,
  FIXEDGROUP_MANAGE_ANY,
  FIXEDGROUP_VIEW_ANY,
  GROUPING_GENERATE_ANY,
  GROUPING_VIEW_ANY,
  INVITE_CREATE_MATCH,
  INVITE_MANAGE_ANY,
  JOB_MANAGE_ANY,
  LEDGER_MANAGE_ANY,
  LEDGER_VIEW_ANY,
  LINEUP_EDIT_ANY,
  LINEUP_VIEW_ANY,
  MATCH_CREATE_ANY,
  MATCH_EDIT_ANY,
  MATCH_STATUS_ANY,
  MATCH_VIEW_ANY,
  MESSAGE_MANAGE_ANY,
  PLAYER_EDIT_ANY,
  PLAYER_EDIT_OWN,
  PLAYER_VIEW_ANY,
  REGISTRATION_CREATE_OWN,
  REGISTRATION_REMOVE_ANY,
  ROLE_MANAGE_ANY,
  ROLE_VIEW_ANY,
  SETTINGS_MANAGE_ANY,
  SETTINGS_VIEW_ANY,
  SPONSOR_MANAGE_ANY,
  STATS_MANAGE_ANY,
  USER_APPROVE_ANY,
  VOTE_CREATE_ANY,
  VOTE_MANAGE_ANY,
  VOTE_VIEW_ANY,
} as const;

export type PermissionCode = (typeof PERMISSIONS)[keyof typeof PERMISSIONS];
export type PermissionGrant = Iterable<string> | null | undefined;

export const ALL_PERMISSIONS = Object.values(PERMISSIONS) as readonly PermissionCode[];

/** 仅 C 端使用、不构成后台准入的权限（与后端 BackendPermissions 保持一致）。 */
const C_ONLY_PERMISSIONS: ReadonlySet<string> = new Set([
  ACTIVITY_SIGNUP_OWN,
  ATTENDANCE_CHECKIN_OWN,
  EVENT_CREATE_OWN,
  EVENT_EDIT_OWN,
  PLAYER_EDIT_OWN,
  REGISTRATION_CREATE_OWN,
  INVITE_CREATE_MATCH,
  CONTENT_CREATE_OWN,
  DASHBOARD_VIEW_ANY,
]);

export const ADMIN_SECTIONS = [
  'matches',
  'registrations',
  'events',
  'lineup',
  'grouping',
  'players',
  'roles',
  'settings',
  'jobs',
  'audit',
  'invites',
  'activities',
  'ledger',
  'votes',
  'sponsors',
  'fixedgroups',
  'messages',
  'statsimports',
] as const;

export type AdminSection = (typeof ADMIN_SECTIONS)[number];

export function isAdminSection(value: string): value is AdminSection {
  return (ADMIN_SECTIONS as readonly string[]).includes(value);
}

/** 05 §5.1 B 端分区权限映射。 */
export const ADMIN_SECTION_PERMISSIONS: Record<AdminSection, readonly PermissionCode[]> = {
  matches: [MATCH_VIEW_ANY],
  registrations: [ATTENDANCE_VIEW_ANY],
  events: [EVENT_EDIT_ANY],
  lineup: [LINEUP_VIEW_ANY],
  grouping: [GROUPING_VIEW_ANY],
  players: [PLAYER_VIEW_ANY],
  roles: [ROLE_VIEW_ANY],
  settings: [SETTINGS_VIEW_ANY],
  jobs: [JOB_MANAGE_ANY],
  audit: [AUDIT_VIEW_ANY],
  invites: [INVITE_MANAGE_ANY],
  activities: [ACTIVITY_MANAGE_ANY],
  ledger: [LEDGER_VIEW_ANY],
  votes: [VOTE_MANAGE_ANY],
  sponsors: [SPONSOR_MANAGE_ANY],
  fixedgroups: [FIXEDGROUP_MANAGE_ANY],
  messages: [MESSAGE_MANAGE_ANY],
  statsimports: [STATS_MANAGE_ANY],
};

export function hasPermission(
  granted: PermissionGrant,
  required: PermissionCode | readonly PermissionCode[],
): boolean {
  if (!granted) {
    return false;
  }
  const pool = granted instanceof Set ? granted : new Set(granted);
  const requiredList = Array.isArray(required) ? required : [required];
  return requiredList.every((code) => pool.has(code));
}

/** 外挂（GUEST 角色）不具备后台准入，即使持有查看类后台权限码（P-196）。 */
export function hasBackendPermission(
  granted: PermissionGrant,
  roles: readonly string[] | null | undefined,
): boolean {
  if (roles?.includes(GUEST_ROLE)) {
    return false;
  }
  if (!granted) {
    return false;
  }
  for (const code of granted) {
    if (!C_ONLY_PERMISSIONS.has(code)) {
      return true;
    }
  }
  return false;
}

export function canAccessSection(granted: PermissionGrant, section: AdminSection): boolean {
  return hasPermission(granted, ADMIN_SECTION_PERMISSIONS[section]);
}
