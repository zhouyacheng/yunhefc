import type { LineupView, MatchEvent, MatchSummary } from '../types/api';
import { isInternalMatchType } from './match-type';
import { positionText } from './presentation';

/** 与 packages/shared/src/lineup.ts 同口径的比赛事件标识（小程序不依赖 workspace 包）。 */
export type LineupMarkerKind = 'goal' | 'penalty' | 'own-goal' | 'assist';

export interface LineupMarkerIcon {
  key: string;
  kind: LineupMarkerKind;
  icon: string;
  /** 图标角标短字（点球=点、乌龙球=乌）；普通进球/助攻为空字符串。 */
  text: string;
}

/** 与 packages/shared/src/lineup.ts 的 LineupPlayerMarkers 同口径。 */
export interface LineupPlayerMarkers {
  goals: number;
  penalties: number;
  ownGoals: number;
  assists: number;
  icons: LineupMarkerIcon[];
  /** 无障碍/提示文案，仅列有值的类型；无标识时为空字符串。 */
  label: string;
}

export interface LineupSlotRow {
  slotKey: string;
  x: number;
  y: number;
  roleText: string;
  jerseyText: string;
  name: string;
  filled: boolean;
  /** 已落位球员 ID；空槽位为 null。 */
  playerId: number | null;
  /** 正式球员且非空位时可点击跳转 MP20；外挂与空位为 false。 */
  clickable: boolean;
  /** 本场进球/助攻标识（仅当前侧别 GOAL 事件）；空槽位为空数组。 */
  markers: LineupMarkerIcon[];
  /** 无障碍/提示文案，如「进球 1 次，助攻 1 次」；无标识为空字符串。 */
  markerLabel: string;
  /** 可点击跳转球员的无障碍名称，包含标识文案。 */
  ariaLabel: string;
}

export interface LineupBenchRow {
  id: number;
  label: string;
  /** 正式球员可点击跳转 MP20；外挂为 false。 */
  clickable: boolean;
  markers: LineupMarkerIcon[];
  markerLabel: string;
  ariaLabel: string;
}

export interface LineupBoardView {
  formationName: string;
  slots: LineupSlotRow[];
  bench: LineupBenchRow[];
  opponent: boolean;
}

/** 对外比赛中非我方一侧仅记录阵型与空槽位。 */
function isOpponentLineupSide(
  match: Pick<MatchSummary, 'type' | 'ourSide'> | null | undefined,
  side: number,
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

/** 与 C03 lineupPlayerLabel 一致：姓名 + 球衣号，不带位置后缀。 */
function playerLabel(player: { name: string; jersey?: number | null }): string {
  const jersey = player.jersey === null || player.jersey === undefined ? '' : ` #${player.jersey}`;
  return `${player.name}${jersey}`;
}

type MarkerCounts = Omit<LineupPlayerMarkers, 'icons' | 'label'>;

/**
 * 按球员汇总本场标识：GOAL 分普通进球/点球，乌龙球单列，助攻只随 GOAL；
 * 按事件 team 归属到对应侧别；牌与换人不计。与 packages/shared/src/lineup.ts 同口径。
 */
function lineupEventMarkers(
  events: readonly MatchEvent[],
  side: LineupView['side'],
): Map<number, LineupPlayerMarkers> {
  const counts = new Map<number, MarkerCounts>();
  const bump = (playerId: number, kind: keyof MarkerCounts) => {
    const current =
      counts.get(playerId) ?? { goals: 0, penalties: 0, ownGoals: 0, assists: 0 };
    current[kind] += 1;
    counts.set(playerId, current);
  };
  for (const event of events) {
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
      icons.push({ key: `goal-${index}`, kind: 'goal', icon: '⚽', text: '' });
    }
    for (let index = 0; index < penalties; index += 1) {
      icons.push({ key: `penalty-${index}`, kind: 'penalty', icon: '⚽', text: '点' });
    }
    for (let index = 0; index < ownGoals; index += 1) {
      icons.push({
        key: `own-goal-${index}`,
        kind: 'own-goal',
        icon: '⚽',
        text: '乌',
      });
    }
    for (let index = 0; index < assists; index += 1) {
      icons.push({ key: `assist-${index}`, kind: 'assist', icon: '👟', text: '' });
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

export function buildLineupBoard(
  lineup: LineupView,
  match: Pick<MatchSummary, 'type' | 'ourSide'>,
  guestIds: ReadonlySet<number> | null = new Set(),
  events: readonly MatchEvent[] = [],
): LineupBoardView {
  const starterBySlot = new Map(lineup.starters.map((starter) => [starter.slotKey, starter]));
  const markerMap = lineupEventMarkers(events, lineup.side);
  return {
    formationName: lineup.formation.name,
    slots: lineup.formation.slots.map((slot) => {
      const starter = starterBySlot.get(slot.slotKey);
      const player = starter?.player ?? null;
      const markers = player ? (markerMap.get(player.id) ?? null) : null;
      return {
        slotKey: slot.slotKey,
        x: slot.x,
        y: slot.y,
        roleText: positionText(slot.role),
        jerseyText: player ? `#${player.jersey ?? '—'}` : '',
        name: player ? player.name : '空位',
        filled: Boolean(player),
        playerId: player ? player.id : null,
        clickable: player !== null && guestIds !== null && !guestIds.has(player.id),
        markers: markers?.icons ?? [],
        markerLabel: markers?.label ?? '',
        ariaLabel: player ? `${player.name} 的比赛数据${markers ? `，${markers.label}` : ''}` : '',
      };
    }),
    bench: lineup.bench.map((player) => {
      const markers = markerMap.get(player.id) ?? null;
      const label = playerLabel(player);
      return {
        id: player.id,
        label,
        clickable: guestIds !== null && !guestIds.has(player.id),
        markers: markers?.icons ?? [],
        markerLabel: markers?.label ?? '',
        ariaLabel: `${label} 的比赛数据${markers ? `，${markers.label}` : ''}`,
      };
    }),
    opponent: isOpponentLineupSide(match, lineup.side),
  };
}
