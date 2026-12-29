import {
  MATCH_STATUS_CANCELLED,
  MATCH_STATUS_FINISHED,
  MATCH_STATUS_POSTPONED,
  isInternalMatchType,
  type MatchEvent,
  type MatchSide,
  type MatchStatus,
  type MatchType,
} from './match';

/** 05 §4 FormationTemplate.slots。 */
export interface FormationSlot {
  slotKey: string;
  role: number;
  roleLabel: string;
  x: number;
  y: number;
}

/** 05 §4 FormationTemplate；预置模板不可改删。 */
export interface FormationTemplate {
  id: number;
  name: string;
  isPreset: boolean;
  baseTemplateId?: number | null;
  slots: FormationSlot[];
}

/** LIN-05 不分页集合。 */
export interface FormationTemplateListResponse {
  items: FormationTemplate[];
}

export interface FormationTemplateResponse {
  template: FormationTemplate;
}

export interface FormationTemplateCreateRequest {
  baseTemplateId: number;
  name: string;
}

export interface FormationTemplateRenameRequest {
  name: string;
}

/** 0-HOME（主队）；1-AWAY（客队）。 */
export type LineupSide = 0 | 1;

/** 05 §4 LineupView 的球员引用。 */
export interface LineupPlayer {
  id: number;
  name: string;
  jersey?: number | null;
  position: number;
  positionLabel?: string | null;
}

export interface LineupStarter {
  slotKey: string;
  player?: LineupPlayer | null;
}

/** LIN-01 只读阵容；对手方 starters 仅空槽位、bench 为空。 */
export interface LineupView {
  side: LineupSide;
  formation: FormationTemplate;
  starters: LineupStarter[];
  bench: LineupPlayer[];
}

/** LIN-02 管理端阵容；未保存时 version=0。 */
export interface LineupAdmin extends LineupView {
  version: number;
  updatedAt?: string | null;
  updatedBy?: number | null;
}

export interface LineupSlotInput {
  slotKey: string;
  playerId?: number | null;
}

/** LIN-03 请求体；我方首发 8 人且 playerId 必填，对手方允许空槽位。 */
export interface LineupSaveRequest {
  formationTemplateId: number;
  starters: LineupSlotInput[];
  bench: number[];
  version: number;
}

export interface LineupSaveResponse {
  version: number;
}

export interface LineupTemplateRequest {
  name: string;
}

export interface LineupTemplateResponse {
  templateId: number;
}

/**
 * 对外比赛中非我方一侧仅记录阵型与空槽位；队内/训练赛两边都属我方。
 */
export function isOpponentLineupSide(
  match: { type?: MatchType | null; ourSide?: MatchSide | null } | null | undefined,
  side: LineupSide,
): boolean {
  if (
    !match ||
    match.type === null ||
    match.type === undefined ||
    isInternalMatchType(match.type)
  ) {
    return false;
  }
  return side !== (match.ourSide ?? 0);
}

/** 非终态且未延期可编辑；与 02 §8.1 一致。 */
export function lineupEditable(status: MatchStatus | null | undefined): boolean {
  return (
    status !== null &&
    status !== undefined &&
    status !== MATCH_STATUS_FINISHED &&
    status !== MATCH_STATUS_POSTPONED &&
    status !== MATCH_STATUS_CANCELLED
  );
}

/** 阵容球员的比赛事件标识（P-266/P-267）：进球、点球、乌龙球、助攻使用不同标识。 */
export type LineupMarkerKind = 'goal' | 'penalty' | 'own-goal' | 'assist';

export interface LineupMarkerIcon {
  key: string;
  kind: LineupMarkerKind;
  icon: string;
  /** 图标角标短字（点球=点、乌龙球=乌）；普通进球/助攻为空字符串。 */
  text: string;
}

export interface LineupPlayerMarkers {
  goals: number;
  penalties: number;
  ownGoals: number;
  assists: number;
  icons: LineupMarkerIcon[];
  /** 无障碍/提示文案，仅列有值的类型（如「进球 2 次，点球 1 次，助攻 1 次」）；无标识时为空字符串。 */
  label: string;
}

export const LINEUP_GOAL_ICON = '⚽';
export const LINEUP_ASSIST_ICON = '👟';

type MarkerCounts = Omit<LineupPlayerMarkers, 'icons' | 'label'>;

/**
 * 按球员汇总本场标识：GOAL 分普通进球/点球，乌龙球单列，助攻只随 GOAL；
 * 按事件 team 归属到对应侧别；牌与换人不计。与小程序 utils/lineup-view.ts 同口径。
 */
export function lineupEventMarkers(
  events: readonly MatchEvent[] | null | undefined,
  side: LineupSide,
): Map<number, LineupPlayerMarkers> {
  const counts = new Map<number, MarkerCounts>();
  const bump = (playerId: number, kind: keyof MarkerCounts) => {
    const current =
      counts.get(playerId) ?? { goals: 0, penalties: 0, ownGoals: 0, assists: 0 };
    current[kind] += 1;
    counts.set(playerId, current);
  };
  for (const event of events ?? []) {
    if (event.team !== side) {
      continue;
    }
    if (event.type === 1 && event.player) {
      bump(event.player.id, 'ownGoals');
      continue;
    }
    if (event.type !== 0) {
      continue;
    }
    if (event.player) {
      bump(event.player.id, event.penalty ? 'penalties' : 'goals');
    }
    if (event.assistPlayer) {
      bump(event.assistPlayer.id, 'assists');
    }
  }
  const result = new Map<number, LineupPlayerMarkers>();
  for (const [playerId, { goals, penalties, ownGoals, assists }] of counts) {
    const icons: LineupMarkerIcon[] = [];
    for (let index = 0; index < goals; index += 1) {
      icons.push({ key: `goal-${index}`, kind: 'goal', icon: LINEUP_GOAL_ICON, text: '' });
    }
    for (let index = 0; index < penalties; index += 1) {
      icons.push({
        key: `penalty-${index}`,
        kind: 'penalty',
        icon: LINEUP_GOAL_ICON,
        text: '点',
      });
    }
    for (let index = 0; index < ownGoals; index += 1) {
      icons.push({
        key: `own-goal-${index}`,
        kind: 'own-goal',
        icon: LINEUP_GOAL_ICON,
        text: '乌',
      });
    }
    for (let index = 0; index < assists; index += 1) {
      icons.push({
        key: `assist-${index}`,
        kind: 'assist',
        icon: LINEUP_ASSIST_ICON,
        text: '',
      });
    }
    const parts: string[] = [];
    if (goals) {
      parts.push(`进球 ${goals} 次`);
    }
    if (penalties) {
      parts.push(`点球 ${penalties} 次`);
    }
    if (ownGoals) {
      parts.push(`乌龙球 ${ownGoals} 次`);
    }
    if (assists) {
      parts.push(`助攻 ${assists} 次`);
    }
    result.set(playerId, {
      goals,
      penalties,
      ownGoals,
      assists,
      icons,
      label: parts.join('，'),
    });
  }
  return result;
}
