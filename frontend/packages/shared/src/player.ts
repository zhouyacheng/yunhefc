import { PHONE_PATTERN, type PlayerPublic } from './auth';
import { positionText } from './match';

/** 04 §2.4 球员类型。 */
export const PLAYER_TYPE = {
  GUEST: 0,
  PLAYER: 1,
} as const;

/** `app_user.status`：0-PENDING；1-ACTIVE；2-DISABLED。 */
export const USER_STATUS = {
  PENDING: 0,
  ACTIVE: 1,
  DISABLED: 2,
} as const;

export const PLAYER_TYPE_TEXT: Readonly<Record<number, string>> = {
  0: '外挂',
  1: '正式',
};

export const PLAYER_STATUS_TEXT: Readonly<Record<number, string>> = {
  0: '待审核',
  1: '正常',
  2: '已注销',
};

export function playerTypeText(code: number | null | undefined): string {
  return code === null || code === undefined ? '—' : (PLAYER_TYPE_TEXT[code] ?? '—');
}

export type PlayerTypeTone = 'success' | 'info';

/** 类型标签默认色：正式 success、外挂 info；页面可再叠加自定义样式。 */
export function playerTypeTone(code: number | null | undefined): PlayerTypeTone {
  return code === PLAYER_TYPE.PLAYER ? 'success' : 'info';
}

export function playerStatusText(code: number | null | undefined): string {
  return code === null || code === undefined ? '—' : (PLAYER_STATUS_TEXT[code] ?? '—');
}

/** 球员选择/展示行标签：姓名 + 可选号码 + 位置；管理端页面共用。 */
export function playerLabel(player: {
  name: string;
  jersey?: number | null;
  position: number;
}): string {
  const jersey = player.jersey === null || player.jersey === undefined ? '' : ` #${player.jersey}`;
  return `${player.name}${jersey} · ${positionText(player.position)}`;
}

export type PlayerStatusTone = 'success' | 'warning' | 'danger' | 'info';

export function playerStatusTone(status: number | null | undefined): PlayerStatusTone {
  if (status === USER_STATUS.ACTIVE) {
    return 'success';
  }
  if (status === USER_STATUS.PENDING) {
    return 'warning';
  }
  if (status === USER_STATUS.DISABLED) {
    return 'danger';
  }
  return 'info';
}

/** PLR-05 星级筛选档位：1–9 依次为 1 星、1 星半……5 星；max 为开区间上界，第 9 档闭区间 5.00。 */
export const SKILL_LEVELS = [
  { code: 1, label: '1 星', min: 1, max: 1.5 },
  { code: 2, label: '1 星半', min: 1.5, max: 2 },
  { code: 3, label: '2 星', min: 2, max: 2.5 },
  { code: 4, label: '2 星半', min: 2.5, max: 3 },
  { code: 5, label: '3 星', min: 3, max: 3.5 },
  { code: 6, label: '3 星半', min: 3.5, max: 4 },
  { code: 7, label: '4 星', min: 4, max: 4.5 },
  { code: 8, label: '4 星半', min: 4.5, max: 5 },
  { code: 9, label: '5 星', min: 5, max: 5 },
] as const;

export const MIN_SKILL = 1;
export const MAX_SKILL = 5;

export type SkillStar = 'full' | 'half' | 'empty';

/** 半星粒度：小数部分 <0.50 取整星，>=0.50 记半星；固定返回 5 格。 */
export function skillStarParts(skill: number): SkillStar[] {
  const value = Number(skill);
  const hundredths = Number.isFinite(value)
    ? Math.max(0, Math.min(500, Math.round(value * 100)))
    : 0;
  const full = Math.floor(hundredths / 100);
  const half = hundredths % 100 >= 50;
  const empty = MAX_SKILL - full - (half ? 1 : 0);
  return [
    ...Array<SkillStar>(full).fill('full'),
    ...(half ? (['half'] as SkillStar[]) : []),
    ...Array<SkillStar>(empty).fill('empty'),
  ];
}

/** 原始星级保留两位小数，供列表与无障碍标签使用。 */
export function formatSkill(skill: number): string {
  const value = Number(skill);
  return Number.isFinite(value) ? value.toFixed(2) : '0.00';
}

export function skillAriaLabel(skill: number): string {
  return `星级 ${formatSkill(skill)}/5`;
}

/** 两位小数按半星规则映射到档位文案，如 4.25 → 4 星、4.75 → 4 星半。 */
export function skillLevelText(skill: number): string {
  const value = Number(skill);
  const hundredths = Number.isFinite(value)
    ? Math.max(0, Math.min(500, Math.round(value * 100)))
    : 0;
  const full = Math.floor(hundredths / 100);
  const half = hundredths % 100 >= 50;
  if (full >= MAX_SKILL) {
    return '5 星';
  }
  return half ? `${full} 星半` : `${full} 星`;
}

/** PLR-05 默认排序：待审核 → 正式 → 外挂 → 已注销，组内号码升序（无号码在后）。 */
export const PLAYER_DEFAULT_SORT = 'default';

/** PLR-05 sort 白名单；未知字段或清除排序回退默认分组排序。 */
export const PLAYER_SORTABLE_FIELDS = [
  'jersey',
  'skill',
  'position',
  'region',
  'type',
  'status',
  'admin',
] as const;

export type PlayerSortOrder = 'ascending' | 'descending' | null | undefined;

export function playerSort(field: string | null | undefined, order: PlayerSortOrder): string {
  const allowed = (PLAYER_SORTABLE_FIELDS as readonly string[]).includes(field ?? '');
  if (!allowed || !order) {
    return PLAYER_DEFAULT_SORT;
  }
  return `${field}:${order === 'descending' ? 'desc' : 'asc'}`;
}

export function playerApprovable(player: { status: number | null }): boolean {
  return player.status === USER_STATUS.PENDING;
}

export function playerConvertible(player: { status: number | null; type: number }): boolean {
  return player.status === USER_STATUS.ACTIVE && player.type === PLAYER_TYPE.GUEST;
}

export function playerDemotable(player: { status: number | null; type: number }): boolean {
  return player.status === USER_STATUS.ACTIVE && player.type === PLAYER_TYPE.PLAYER;
}

export function playerDisableable(player: { status: number | null }): boolean {
  return player.status === USER_STATUS.ACTIVE;
}

export function playerRestorable(player: { status: number | null }): boolean {
  return player.status === USER_STATUS.DISABLED;
}

/** 账号是否正常（ACTIVE）；仅正常状态账号可被分配角色等。 */
export function isAccountActive(status: number | null | undefined): boolean {
  return status === USER_STATUS.ACTIVE;
}

export interface PlayerPositions {
  secondary: number | null;
  third: number | null;
}

/** 保证第一/第二/第三位置互异且第三位置依赖第二位置。 */
export function normalizePlayerPositions(
  primary: number,
  secondary: number | null,
  third: number | null,
): PlayerPositions {
  const nextSecondary = secondary === primary ? null : secondary;
  let nextThird = third;
  if (
    nextThird !== null &&
    (nextSecondary === null || nextThird === primary || nextThird === nextSecondary)
  ) {
    nextThird = null;
  }
  return { secondary: nextSecondary, third: nextThird };
}

export const MAX_REMARK_LENGTH = 200;

/** 备注长度校验；空值视为无备注。 */
export function remarkError(remark: string | null | undefined): string | null {
  return (remark ?? '').trim().length > MAX_REMARK_LENGTH
    ? `备注最多 ${MAX_REMARK_LENGTH} 个字符`
    : null;
}

/** PLR-10 公开球员身份字段；与 PLR-01 的 PlayerPublic 同源，仅去掉类型与出场数。 */
export type PlayerIdentity = Omit<PlayerPublic, 'type' | 'appearances'>;

/** PLR-10 单场个人数据；比分为有效比分，缺失时为 null。 */
export interface PlayerMatchRecord {
  matchId: number;
  startAt: string;
  season: string;
  seasonMatchNo: number;
  totalMatchNo: number;
  homeTeamName: string;
  awayTeamName: string;
  scoreHome: number | null;
  scoreAway: number | null;
  goals: number;
  assists: number;
}

/** PLR-10 响应：球员身份 + 所选赛季逐场记录（不分页）。 */
export interface PlayerMatchesView {
  player: PlayerIdentity;
  season: string;
  items: PlayerMatchRecord[];
}

export interface PlayerProfileInput {
  name: string;
  jersey: number | null;
  region: string;
  position: number;
  secondaryPosition: number | null;
  thirdPosition: number | null;
  skill: number;
  remark?: string | null;
}

/** PLR-06 前端校验，与后端 `PlayerUpdateRequest` 的范围保持一致。 */
export function playerProfileError(input: PlayerProfileInput): string | null {
  const name = input.name.trim();
  if (!name) {
    return '请输入姓名';
  }
  if (name.length > 32) {
    return '姓名最多 32 个字符';
  }
  if (
    input.jersey !== null &&
    (!Number.isInteger(input.jersey) || input.jersey < 0 || input.jersey > 65535)
  ) {
    return '号码必须为 0–65535 的整数';
  }
  if (input.region.trim().length > 64) {
    return '地区最多 64 个字符';
  }
  const remarkIssue = remarkError(input.remark);
  if (remarkIssue) {
    return remarkIssue;
  }
  if (![0, 1, 2, 3].includes(input.position)) {
    return '请选择第一位置';
  }
  if (input.secondaryPosition !== null && ![0, 1, 2, 3].includes(input.secondaryPosition)) {
    return '第二位置必须为 0–3';
  }
  if (input.thirdPosition !== null && ![0, 1, 2, 3].includes(input.thirdPosition)) {
    return '第三位置必须为 0–3';
  }
  if (input.secondaryPosition !== null && input.secondaryPosition === input.position) {
    return '第二位置不能与第一位置相同';
  }
  if (input.thirdPosition !== null) {
    if (input.secondaryPosition === null) {
      return '设置第三位置前请先设置第二位置';
    }
    if (input.thirdPosition === input.position) {
      return '第三位置不能与第一位置相同';
    }
    if (input.thirdPosition === input.secondaryPosition) {
      return '第三位置不能与第二位置相同';
    }
  }
  if (
    !Number.isFinite(input.skill) ||
    input.skill < MIN_SKILL ||
    input.skill > MAX_SKILL ||
    Number(input.skill.toFixed(2)) !== input.skill
  ) {
    return '星级必须为 1.00–5.00，最多两位小数';
  }
  return null;
}

/** AUTH-11 沿用后端 `^1\d{10}$`。 */
export function phoneError(phone: string): string | null {
  return PHONE_PATTERN.test(phone.trim()) ? null : '手机号格式不正确';
}
