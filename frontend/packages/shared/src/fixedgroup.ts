/** M20 季度固定小组共享类型与展示口径（05 §3.21 FGR-01~08、02 §5.18/§6.18、P-191）。 */

import { positionText } from './match';

/** 0-草稿；1-已公示（02 §6.18）。 */
export const FIXED_GROUP_STATUS_TEXT: Readonly<Record<number, string>> = {
  0: '草稿',
  1: '已公示',
};

export function fixedGroupStatusText(status: number): string {
  return FIXED_GROUP_STATUS_TEXT[status] ?? '—';
}

export function fixedGroupStatusTone(status: number): 'info' | 'success' {
  return status === 1 ? 'success' : 'info';
}

const GROUP_NAMES = ['', '一组', '二组', '三组', '四组', '五组', '六组', '七组', '八组'] as const;

/** 组名由组号派生，与服务端 FixedGroupNames 同口径。 */
export function fixedGroupName(groupNo: number): string {
  return GROUP_NAMES[groupNo] ?? `${groupNo}组`;
}

/** 比赛开赛日（YYYY-MM-DD 前缀）所在自然季度，如 2027-02-01 → 2027Q1。 */
export function fixedGroupQuarterOf(date: string | null | undefined): string | null {
  if (!date) {
    return null;
  }
  const match = /^(\d{4})-(\d{2})/.exec(date);
  if (!match) {
    return null;
  }
  const month = Number(match[2]);
  if (month < 1 || month > 12) {
    return null;
  }
  return `${match[1]}Q${Math.floor((month - 1) / 3) + 1}`;
}

/** 统计窗口：起（含）与统计日（含），格式 YYYY-MM-DD。 */
export interface FixedGroupStatsWindow {
  start: string;
  end: string;
}

/** FGR-03 成员快照；四项统计为生成时快照，星级/胜率可能为 null（无出场）。 */
export interface FixedGroupMember {
  playerId: number;
  name: string;
  jersey: number | null;
  position: number | null;
  positionLabel: string | null;
  secondaryPosition: number | null;
  thirdPosition: number | null;
  avatarUrl: string | null;
  rankNo: number;
  attendancePresent: number;
  attendanceTotal: number;
  /** 0–1 比率，展示统一换算为百分比。 */
  attendanceRate: number;
  star: number;
  winRate: number | null;
  goals: number;
  assists: number;
}

export interface FixedGroup {
  id: number;
  groupNo: number;
  name: string;
  members: FixedGroupMember[];
}

/** FGR-01 当前公示（05 §4）；无已公示周期时 quarter/publishedAt/statsWindow 为 null、groups/pool 为空。 */
export interface FixedGroupPublic {
  quarter: string | null;
  publishedAt: string | null;
  statsWindow: FixedGroupStatsWindow | null;
  groups: FixedGroup[];
  pool: FixedGroupMember[];
}

/** 分组视图中的侧别固定组（05 §4 FixedGroupRef）。 */
export interface FixedGroupRef {
  id: number;
  groupNo: number;
  name: string;
}

/** 自动补位来源（05 §4 FixedGroupFill）；groupNo 为侧别字母 A/B。 */
export interface FixedGroupFill {
  playerId: number;
  name: string;
  position: number | null;
  positionLabel: string | null;
  groupNo: string;
  reason: string;
}

/** 分组视图的 A/B 侧别固定组（GRP-01/02/05，仅 strategy=2 返回）。 */
export interface GroupingFixedGroups {
  A: FixedGroupRef[];
  B: FixedGroupRef[];
}

export interface FixedGroupCycleSummary {
  id: number;
  quarter: string;
  status: number;
  statusLabel: string;
  statsWindow: FixedGroupStatsWindow;
  publishedAt: string | null;
  generatedAt: string;
  /** 生成人用户 ID；定时任务生成时为 null。 */
  generatedBy: number | null;
  generatedByName: string | null;
}

export interface FixedGroupCycleDetail {
  id: number;
  quarter: string;
  status: number;
  statusLabel: string;
  publishedAt: string | null;
  generatedAt: string;
  statsWindow: FixedGroupStatsWindow;
  seed: number;
  rosterFingerprint: string;
  warnings: string[];
  groups: FixedGroup[];
  pool: FixedGroupMember[];
}

/** FGR-08 组对历史；sideA/sideB 为固定组号。 */
export interface FixedGroupPairing {
  matchId: number;
  matchTitle: string;
  startAt: string;
  sideA: number[];
  sideB: number[];
}

export interface FixedGroupPairings {
  items: FixedGroupPairing[];
}

/** FGR-05 请求体：组号 1–N 连续，groups 与 pool 恰好覆盖周期全部成员。 */
export interface FixedGroupAdjustGroup {
  groupNo: number;
  playerIds: number[];
}

export interface FixedGroupAdjustRequest {
  groups: FixedGroupAdjustGroup[];
  pool: number[];
  expectedFingerprint: string;
}

/** FGR-07 请求体：固定组梯队内跨组等额互换。 */
export interface FixedGroupSwapRequest {
  outGroupNo: number;
  outPlayerId: number;
  inGroupNo: number;
  inPlayerId: number;
}

/** 03/06 §215：三级位置齐全且互不相同（门将不要求每组一人）。 */
export function hasCompleteFixedGroupPositions(
  member: Pick<FixedGroupMember, 'position' | 'secondaryPosition' | 'thirdPosition'>,
): boolean {
  const { position, secondaryPosition, thirdPosition } = member;
  if (position === null || secondaryPosition === null || thirdPosition === null) {
    return false;
  }
  return new Set([position, secondaryPosition, thirdPosition]).size === 3;
}

/** 已公示前的阻断项：固定组成员三级位置未齐（机动池不校验）。 */
export function fixedGroupMembersMissingPositions(
  detail: Pick<FixedGroupCycleDetail, 'groups'>,
): FixedGroupMember[] {
  return detail.groups
    .flatMap((group) => group.members)
    .filter((member) => !hasCompleteFixedGroupPositions(member))
    .sort((a, b) => a.rankNo - b.rankNo || a.playerId - b.playerId);
}

/** 球员展示名：优先「姓名 #号码」，无号码仅姓名。 */
export function fixedGroupMemberLabel(member: Pick<FixedGroupMember, 'name' | 'jersey'>): string {
  return member.jersey === null || member.jersey === undefined
    ? member.name
    : `${member.name} #${member.jersey}`;
}

/** 比率 0–1 → 一位小数百分比；null（无出场）展示「—」。 */
export function fixedGroupRateText(rate: number | null | undefined): string {
  if (rate === null || rate === undefined || Number.isNaN(rate)) {
    return '—';
  }
  return `${(rate * 100).toFixed(1)}%`;
}

/** 组号列表 → 中文组名列表，如 [1, 5] →「一组、五组」。 */
export function fixedGroupLabels(groupNos: readonly number[]): string {
  return groupNos.map(fixedGroupName).join('、');
}

/** 侧别固定组文案，如「A = 一组 + 五组」；空列表返回空串（C03/MP04）。 */
export function fixedGroupSideText(side: string, refs: readonly FixedGroupRef[]): string {
  return refs.length ? `${side} = ${refs.map((ref) => ref.name).join(' + ')}` : '';
}

/** 自动补位来源文案（05 §4 FixedGroupFill.reason）。 */
export const FIXED_GROUP_FILL_REASON_TEXT: Readonly<Record<string, string>> = {
  POSITION_MATCH: '位置补位',
  LEAST_FILLED: '较少补入',
};

export function fixedGroupFillReasonText(reason: string): string {
  return FIXED_GROUP_FILL_REASON_TEXT[reason] ?? reason;
}

/** 自动补位行，如「A：张三（前锋 · 位置补位）」。位置按 code 显示中文（P-201 口径，不采信后端 positionLabel 枚举名）。 */
export function fixedGroupFillText(fill: FixedGroupFill): string {
  const position = positionText(fill.position);
  return `${fill.groupNo}：${fill.name}（${position} · ${fixedGroupFillReasonText(fill.reason)}）`;
}

const OUTFIELD_POSITIONS = [
  { code: 1, label: '后卫' },
  { code: 2, label: '中场' },
  { code: 3, label: '前锋' },
] as const;

export interface FixedGroupCoverage {
  present: string[];
  missing: string[];
}

/** 外场位置覆盖：按第一位置统计后卫/中场/前锋；门将不参与（比赛选组时按两队合计校验）。 */
export function fixedGroupOutfieldCoverage(
  members: readonly Pick<FixedGroupMember, 'position'>[],
): FixedGroupCoverage {
  const positions = new Set(members.map((member) => member.position));
  const present: string[] = [];
  const missing: string[] = [];
  for (const { code, label } of OUTFIELD_POSITIONS) {
    (positions.has(code) ? present : missing).push(label);
  }
  return { present, missing };
}

/** 位置缺口文案，如「缺少中场、前锋」；无缺口返回空串。 */
export function fixedGroupGapText(coverage: FixedGroupCoverage): string {
  return coverage.missing.length ? `缺少${coverage.missing.join('、')}` : '';
}

/** 进球+助攻合并展示口径（C17 四项统计之一）。 */
export function fixedGroupGoalsAssists(
  member: Pick<FixedGroupMember, 'goals' | 'assists'>,
): number {
  return member.goals + member.assists;
}
