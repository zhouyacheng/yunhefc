import type {
  FixedGroupFill,
  FixedGroupRef,
  GroupedPlayer,
  GroupingStrategy,
  GroupingView,
  MatchSummary,
} from '../types/api';
import { positionText } from './presentation';
import { starParts, type SkillStarMark } from './skill';

export interface GroupingPlayerRow {
  playerId: number;
  label: string;
  captain: boolean;
  scoreText: string;
  stars: SkillStarMark[];
  /** 正式球员可点击跳转 MP20；外挂为 false。 */
  clickable: boolean;
}

export interface GroupingBucketView {
  key: number;
  label: string;
  players: GroupingPlayerRow[];
}

export interface GroupingColumnView {
  key: 'A' | 'B';
  teamName: string;
  label: string;
  totalText: string;
  buckets: GroupingBucketView[];
}

export interface GroupingDistributionRow {
  key: number;
  label: string;
  a: number;
  b: number;
}

export interface GroupingSummaryView {
  aTotalText: string;
  aTeamName: string;
  bTotalText: string;
  bTeamName: string;
  diffText: string;
}

export interface GroupingBoardView {
  hasGrouping: boolean;
  statusText: string;
  strategyText: string;
  /** 策略 2 的侧别固定组，如「A = 一组 + 五组」。 */
  sideRefs: string[];
  /** 策略 2 的自动补位来源，如「A：张三（前锋 · 位置补位）」。 */
  fills: string[];
  diffText: string;
  warnings: string[];
  columns: GroupingColumnView[];
  distribution: GroupingDistributionRow[];
}

/** 分组策略中文名（与 shared GROUPING_STRATEGY_TEXT 同值，MP23 分组规则页复用）。 */
export const GROUPING_STRATEGY_TEXT: Readonly<Record<GroupingStrategy, string>> = {
  0: '按球员星级均衡',
  1: '按位置均衡',
  2: '按固定小组',
};

const EMPTY_SCORE_TEXT = '0.00';
const DEFAULT_HOME_TEAM_NAME = '主队';
const DEFAULT_AWAY_TEAM_NAME = '客队';

function teamNameOr(name: string | null | undefined, fallback: string): string {
  return name || fallback;
}

const FILL_REASON_TEXT: Readonly<Record<string, string>> = {
  POSITION_MATCH: '位置补位',
  LEAST_FILLED: '较少补入',
};

function sideRef(side: string, refs: FixedGroupRef[]): string {
  return refs.length ? `${side} = ${refs.map((ref) => ref.name).join(' + ')}` : '';
}

function fillText(fill: FixedGroupFill): string {
  const position = positionText(fill.position);
  const reason = FILL_REASON_TEXT[fill.reason] ?? fill.reason;
  return `${fill.groupNo}：${fill.name}（${position} · ${reason}）`;
}

const BUCKETS = [
  { key: 0, label: positionText(0) },
  { key: 1, label: positionText(1) },
  { key: 2, label: positionText(2) },
  { key: 3, label: positionText(3) },
  { key: -1, label: '位置未知' },
];

function inBucket(position: number, bucket: number): boolean {
  return bucket === -1 ? position < 0 || position > 3 : position === bucket;
}

function playerLabel(player: GroupedPlayer): string {
  const jersey = player.jersey === null || player.jersey === undefined ? '' : ` #${player.jersey}`;
  return `${player.name}${jersey} · ${positionText(player.position)}`;
}

function totalScore(players: GroupedPlayer[]): string {
  return players.reduce((sum, player) => sum + (player.finalScore ?? 0), 0).toFixed(2);
}

function column(
  key: 'A' | 'B',
  label: string,
  players: GroupedPlayer[],
  guestIds: ReadonlySet<number> | null,
): GroupingColumnView {
  return {
    key,
    teamName: label,
    label: `${key} 队 · ${label}`,
    totalText: totalScore(players),
    buckets: BUCKETS.map((bucket) => ({
      key: bucket.key,
      label: bucket.label,
      players: players
        .filter((player) => inBucket(player.position, bucket.key))
        .map((player) => ({
          playerId: player.playerId,
          label: playerLabel(player),
          captain: Boolean(player.captain),
          scoreText: (player.finalScore ?? 0).toFixed(2),
          stars: starParts(player.finalScore),
          clickable: guestIds !== null && !guestIds.has(player.playerId),
        })),
    })),
  };
}

function groupingStrategyText(strategy: GroupingStrategy | null | undefined): string {
  return strategy === 0 || strategy === 1 || strategy === 2
    ? GROUPING_STRATEGY_TEXT[strategy]
    : '';
}

/** C 端可见分组口径：已保存（`savedAt` 非空）且 A/B 至少一侧有名单；草稿或空分组返回 null（P-286）。 */
export function savedGroupingOf<T extends Pick<GroupingView, 'savedAt' | 'teams'>>(
  grouping: T | null | undefined,
): T | null {
  return grouping?.savedAt && (grouping.teams.A.length || grouping.teams.B.length)
    ? grouping
    : null;
}

export function buildGroupingBoard(
  grouping: GroupingView,
  match: Pick<MatchSummary, 'homeTeamName' | 'awayTeamName'>,
  guestIds: ReadonlySet<number> | null = new Set(),
): GroupingBoardView {
  const visible = savedGroupingOf(grouping);
  const teamA = visible ? visible.teams.A : [];
  const teamB = visible ? visible.teams.B : [];
  return {
    hasGrouping: Boolean(visible),
    statusText: visible ? '已保存' : '尚未生成',
    strategyText: visible ? groupingStrategyText(grouping.strategy) : '',
    sideRefs:
      visible && grouping.fixedGroups
        ? [sideRef('A', grouping.fixedGroups.A), sideRef('B', grouping.fixedGroups.B)].filter(
            (text) => text.length > 0,
          )
        : [],
    fills: visible ? (grouping.fills ?? []).map(fillText) : [],
    // 空分组即使残留旧 diff 也按 0.00 展示（P-277）。
    diffText: visible ? (grouping.diff ?? 0).toFixed(2) : EMPTY_SCORE_TEXT,
    warnings: visible ? (grouping.warnings ?? []) : [],
    columns: [
      column('A', teamNameOr(match.homeTeamName, DEFAULT_HOME_TEAM_NAME), teamA, guestIds),
      column('B', teamNameOr(match.awayTeamName, DEFAULT_AWAY_TEAM_NAME), teamB, guestIds),
    ],
    distribution: BUCKETS.map((bucket) => ({
      key: bucket.key,
      label: bucket.label,
      a: teamA.filter((player) => inBucket(player.position, bucket.key)).length,
      b: teamB.filter((player) => inBucket(player.position, bucket.key)).length,
    })),
  };
}

/** 分组卡顶部三格摘要：未分组或摘要未就绪时默认 0.00 与主客队名（P-277）。 */
export function groupingSummaryOf(
  board: Pick<GroupingBoardView, 'columns' | 'diffText'> | null,
  match: Pick<MatchSummary, 'homeTeamName' | 'awayTeamName'> | null,
): GroupingSummaryView {
  return {
    aTotalText: board ? board.columns[0].totalText : EMPTY_SCORE_TEXT,
    aTeamName: teamNameOr(
      board?.columns[0].teamName || match?.homeTeamName,
      DEFAULT_HOME_TEAM_NAME,
    ),
    bTotalText: board ? board.columns[1].totalText : EMPTY_SCORE_TEXT,
    bTeamName: teamNameOr(
      board?.columns[1].teamName || match?.awayTeamName,
      DEFAULT_AWAY_TEAM_NAME,
    ),
    diffText: board ? board.diffText : EMPTY_SCORE_TEXT,
  };
}
