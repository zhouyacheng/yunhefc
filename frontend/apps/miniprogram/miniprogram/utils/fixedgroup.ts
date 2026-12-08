// M20 季度固定小组：MP19 门禁与只读公示视图（02 §5.18/§5.8、05 §3.21 FGR-01）。
// 小程序不依赖 workspace 包，展示口径与 Web features/fixedgroup/presentation.ts 保持同值。
import type { AuthUser, FixedGroupMember, FixedGroupPublic } from '../types/api';
import { formatDateTimeWithYear } from './datetime';
import { FIXEDGROUP_VIEW_ANY, hasPermission, isPending } from './permissions';
import { positionText } from './presentation';
import { starParts, type SkillStarMark } from './skill';

/** C17/MP19 访问态：未登录、待审核、无 fixedgroup:view:any（外挂）与正常可见。 */
export type FixedGroupAccessState = 'guest' | 'pending' | 'blocked' | 'ok';

export function fixedGroupAccessState(
  user: AuthUser | null | undefined,
  permissions: readonly string[] | null | undefined,
): FixedGroupAccessState {
  if (!user) {
    return 'guest';
  }
  if (isPending(user.status)) {
    return 'pending';
  }
  return hasPermission(permissions, FIXEDGROUP_VIEW_ANY) ? 'ok' : 'blocked';
}

/** MP06 首页入口可见性：仅登录的正式球员与管理员（P-191；P-200 自 MP05 迁入）。 */
export function fixedGroupVisible(
  user: AuthUser | null | undefined,
  permissions: readonly string[] | null | undefined,
): boolean {
  return fixedGroupAccessState(user, permissions) === 'ok';
}

export interface FixedGroupMemberView {
  playerId: number;
  name: string;
  jerseyText: string;
  positionText: string;
  rankText: string;
  attendanceText: string;
  star: number;
  stars: SkillStarMark[];
  winRateText: string;
  goalsAssistsText: string;
}

export interface FixedGroupCardView {
  id: number;
  groupNo: number;
  name: string;
  members: FixedGroupMemberView[];
  coverageText: string;
  gapText: string;
}

export interface FixedGroupBoardView {
  hasPublished: boolean;
  quarterText: string;
  windowText: string;
  publishedText: string;
  groups: FixedGroupCardView[];
  pool: FixedGroupMemberView[];
  poolCountText: string;
}

const OUTFIELD_POSITIONS: ReadonlyArray<{ code: number; label: string }> = [
  { code: 1, label: '后卫' },
  { code: 2, label: '中场' },
  { code: 3, label: '前锋' },
];

/** 比率 0–1 → 一位小数百分比；null（无出场）展示「—」。 */
export function fixedGroupRateText(rate: number | null | undefined): string {
  if (rate === null || rate === undefined || Number.isNaN(rate)) {
    return '—';
  }
  return `${(rate * 100).toFixed(1)}%`;
}

function memberView(member: FixedGroupMember): FixedGroupMemberView {
  return {
    playerId: member.playerId,
    name: member.name,
    jerseyText: member.jersey === null ? '—' : `#${member.jersey}`,
    positionText:
      member.position === null ? '—' : member.positionLabel || positionText(member.position),
    rankText: `第${member.rankNo}名`,
    attendanceText: fixedGroupRateText(member.attendanceRate),
    star: member.star,
    stars: starParts(member.star),
    winRateText: fixedGroupRateText(member.winRate),
    goalsAssistsText: String(member.goals + member.assists),
  };
}

/** 外场位置覆盖：按第一位置统计后卫/中场/前锋；门将不参与（比赛选组时按两队合计校验）。 */
function coverageOf(members: readonly FixedGroupMember[]): string[] {
  const positions = new Set(members.map((member) => member.position));
  return OUTFIELD_POSITIONS.filter(({ code }) => positions.has(code)).map(({ label }) => label);
}

/** FGR-01 → MP19 视图；无已公示周期时 quarter 为 null，页面展示空态。 */
export function buildFixedGroupBoard(view: FixedGroupPublic): FixedGroupBoardView {
  const window = view.statsWindow;
  return {
    hasPublished: view.quarter !== null,
    quarterText: view.quarter ?? '',
    windowText: window ? `${window.start} 至 ${window.end}` : '—',
    publishedText: formatDateTimeWithYear(view.publishedAt),
    groups: view.groups.map((group) => {
      const present = coverageOf(group.members);
      const missing = OUTFIELD_POSITIONS.map(({ label }) => label).filter(
        (label) => !present.includes(label),
      );
      return {
        id: group.id,
        groupNo: group.groupNo,
        name: group.name,
        members: group.members.map(memberView),
        coverageText: present.length ? `覆盖 ${present.join(' · ')}` : '',
        gapText: missing.length ? `缺少${missing.join('、')}` : '',
      };
    }),
    pool: view.pool.map(memberView),
    poolCountText: `${view.pool.length} 人`,
  };
}
