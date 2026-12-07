/** C17 季度固定小组只读公示的视图派生（02 §5.18、05 §3.21 FGR-01）。 */
import type { FixedGroupCoverage, FixedGroupMember, FixedGroupPublic } from '@yunhefc/shared';
import {
  fixedGroupGapText,
  fixedGroupGoalsAssists,
  fixedGroupOutfieldCoverage,
  fixedGroupRateText,
  formatDateTime,
  positionText,
} from '@yunhefc/shared';

export interface FixedGroupMemberRow {
  playerId: number;
  name: string;
  jerseyText: string;
  positionText: string;
  rankText: string;
  attendanceText: string;
  star: number;
  winRateText: string;
  goalsAssistsText: string;
}

export interface FixedGroupCardView {
  id: number;
  groupNo: number;
  name: string;
  members: FixedGroupMemberRow[];
  coverage: FixedGroupCoverage;
  gapText: string;
}

export interface FixedGroupBoardView {
  hasPublished: boolean;
  quarterText: string;
  windowText: string;
  publishedText: string;
  groups: FixedGroupCardView[];
  pool: FixedGroupMemberRow[];
  poolCountText: string;
}

function memberRow(member: FixedGroupMember): FixedGroupMemberRow {
  return {
    playerId: member.playerId,
    name: member.name,
    jerseyText: member.jersey === null ? '—' : `#${member.jersey}`,
    positionText:
      member.position === null ? '—' : member.positionLabel || positionText(member.position),
    rankText: `第${member.rankNo}名`,
    attendanceText: fixedGroupRateText(member.attendanceRate),
    star: member.star,
    winRateText: fixedGroupRateText(member.winRate),
    goalsAssistsText: String(fixedGroupGoalsAssists(member)),
  };
}

/** FGR-01 → C17 视图；无已公示周期时 quarter 为 null，页面展示空态。 */
export function buildFixedGroupBoard(view: FixedGroupPublic): FixedGroupBoardView {
  const hasPublished = view.quarter !== null;
  const window = view.statsWindow;
  return {
    hasPublished,
    quarterText: view.quarter ?? '',
    windowText: window ? `${window.start} 至 ${window.end}` : '—',
    publishedText: view.publishedAt ? formatDateTime(view.publishedAt) : '—',
    groups: view.groups.map((group) => {
      const coverage = fixedGroupOutfieldCoverage(group.members);
      return {
        id: group.id,
        groupNo: group.groupNo,
        name: group.name,
        members: group.members.map(memberRow),
        coverage,
        gapText: fixedGroupGapText(coverage),
      };
    }),
    pool: view.pool.map(memberRow),
    poolCountText: `${view.pool.length} 人`,
  };
}
