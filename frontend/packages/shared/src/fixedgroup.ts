/** M20 季度固定小组共享类型与展示口径（05 §3.21 FGR-01~08、02 §5.18/§6.18、P-191）。 */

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
  positionLabel: string;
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

export interface FixedGroupCycleSummary {
  id: number;
  quarter: string;
  status: number;
  statusLabel: string;
  statsWindow: FixedGroupStatsWindow;
  publishedAt: string | null;
  generatedAt: string;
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

/** 球员展示名：优先「姓名（号码号）」，无号码仅姓名。 */
export function fixedGroupMemberLabel(member: Pick<FixedGroupMember, 'name' | 'jersey'>): string {
  return member.jersey === null || member.jersey === undefined
    ? member.name
    : `${member.name}（${member.jersey}号）`;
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
