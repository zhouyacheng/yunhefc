// 相互配合（助攻）MP22：分块矩阵、前 10 组合与 ECharts 配置（02 §5.21、05 §3.24 COOP-01）。
// 小程序不依赖 workspace 包，展示口径与 Web/shared 保持同值。
import type { CooperationPlayer, CooperationView } from '../types/api';
import {
  CHART_AXIS_LINE,
  CHART_AXIS_TEXT,
  CHART_COLORS,
  CHART_SPLIT_LINE,
  CHART_SURFACE,
} from './chart-theme';

export const COOPERATION_BLOCK_SIZE = 11;
/** 超过 5 行（即 6 行起）时使用加高画布。 */
export const COOPERATION_TALL_CHART_MIN_ROWS = 6;

export function cooperationPlayerLabel(player: Pick<CooperationPlayer, 'name' | 'jersey'>): string {
  return player.jersey === null || player.jersey === undefined
    ? player.name
    : `${player.jersey} ${player.name}`;
}

/** 单元格点击提示文案（与 Web CooperationMatrix.vue cellTitle 同口径）；对角或无配合返回空串。 */
export function cooperationCellTitle(
  rowLabel: string,
  column: CooperationPlayer,
  count: number,
  self: boolean,
): string {
  if (self || count <= 0) {
    return '';
  }
  return `${rowLabel} 助攻 ${cooperationPlayerLabel(column)} ${count} 次`;
}

export function cooperationGuestHint(guestInvolvedAssists: number): string | null {
  if (guestInvolvedAssists <= 0) {
    return null;
  }
  return `另有 ${guestInvolvedAssists} 次助攻涉及外挂球员，已计入对应球员总计，不在矩阵与前 10 名球员中展示`;
}

/** 矩阵热力档位：0 无配合；1（1–2 次）；2（3–5 次）；3（6–9 次）；4（10+ 次）。 */
export type CooperationHeatLevel = 0 | 1 | 2 | 3 | 4;

export function cooperationHeatLevel(count: number): CooperationHeatLevel {
  if (count <= 0) {
    return 0;
  }
  if (count <= 2) {
    return 1;
  }
  if (count <= 5) {
    return 2;
  }
  if (count <= 9) {
    return 3;
  }
  return 4;
}

export interface CooperationMatrixCellView {
  self: boolean;
  text: string;
  heat: CooperationHeatLevel;
  /** WXML 类名（WXML 不支持模板字符串拼接）。 */
  heatClass: string;
  /** 点击提示文案（与 Web title 同口径）；无配合或对角为空字符串。 */
  title: string;
}

export interface CooperationMatrixBlock {
  columns: CooperationPlayer[];
  rows: {
    key: number;
    player: CooperationPlayer;
    label: string;
    cells: CooperationMatrixCellView[];
  }[];
}

export interface CooperationMatrixBlockRow {
  rowPlayers: CooperationPlayer[];
  blocks: CooperationMatrixBlock[];
}

export interface CooperationColumnChunk {
  columns: CooperationPlayer[];
  totals: number[];
}

export interface CooperationTopRow {
  first: CooperationPlayer;
  second: CooperationPlayer;
  pairLabel: string;
  total: number;
  firstToSecond: number;
  secondToFirst: number;
}

export interface CooperationBoard {
  players: CooperationPlayer[];
  hasData: boolean;
  rowChunks: CooperationMatrixBlockRow[];
  columnChunks: CooperationColumnChunk[];
  topRows: CooperationTopRow[];
  /** 是否使用加高画布（超过 5 行）。 */
  tallChart: boolean;
  totalAssists: number;
  guestHint: string | null;
}

function chunk<T>(items: T[], size: number): T[][] {
  const chunks: T[][] = [];
  for (let index = 0; index < items.length; index += size) {
    chunks.push(items.slice(index, index + size));
  }
  return chunks;
}

/** 与 shared buildCooperationBoard 同口径：按接口排序分 11×11 块并汇总前 10 组合。 */
export function buildCooperationBoard(view: CooperationView): CooperationBoard {
  const players = view.players;
  const playerById = new Map(players.map((player) => [player.playerId, player]));
  const counts = new Map<number, Map<number, number>>();
  for (const cell of view.cells) {
    const byTarget = counts.get(cell.fromPlayerId) ?? new Map<number, number>();
    byTarget.set(cell.toPlayerId, cell.count);
    counts.set(cell.fromPlayerId, byTarget);
  }
  const columnChunks: CooperationColumnChunk[] = chunk(players, COOPERATION_BLOCK_SIZE).map(
    (columns) => ({ columns, totals: columns.map((column) => column.assistedGoals) }),
  );
  const rowChunks: CooperationMatrixBlockRow[] = chunk(players, COOPERATION_BLOCK_SIZE).map(
    (rowPlayers) => ({
      rowPlayers,
      blocks: columnChunks.map(({ columns }) => ({
        columns,
        rows: rowPlayers.map((rowPlayer) => {
          const label = cooperationPlayerLabel(rowPlayer);
          return {
            key: rowPlayer.playerId,
            player: rowPlayer,
            label,
            cells: columns.map((column) => {
              const self = rowPlayer.playerId === column.playerId;
              const count = self
                ? 0
                : (counts.get(rowPlayer.playerId)?.get(column.playerId) ?? 0);
              const heat = self ? 0 : cooperationHeatLevel(count);
              return {
                self,
                text: count > 0 ? String(count) : '',
                heat,
                heatClass: heat > 0 ? `cooperation-cell--heat-${heat}` : '',
                title: cooperationCellTitle(label, column, count, self),
              };
            }),
          };
        }),
      })),
    }),
  );
  const topRows: CooperationTopRow[] = view.topPairs.flatMap((pair) => {
    const first = playerById.get(pair.firstPlayerId);
    const second = playerById.get(pair.secondPlayerId);
    if (!first || !second) {
      return [];
    }
    const label = `${cooperationPlayerLabel(first)} ⇄ ${cooperationPlayerLabel(second)}`;
    return [
      {
        first,
        second,
        pairLabel: label,
        total: pair.total,
        firstToSecond: pair.firstToSecond,
        secondToFirst: pair.secondToFirst,
      },
    ];
  });
  return {
    players,
    hasData: players.length > 0,
    rowChunks,
    columnChunks,
    topRows,
    tallChart: topRows.length >= COOPERATION_TALL_CHART_MIN_ROWS,
    totalAssists: view.totalAssists,
    guestHint: cooperationGuestHint(view.guestInvolvedAssists),
  };
}


const FORWARD_NAME = '→ 前者助攻后者';
const BACKWARD_NAME = '← 后者助攻前者';

/** 前 10 组合横向堆叠条形图（→ / ←），第 1 名在顶部；堆叠末端直接标注总数。 */
export function buildCooperationTopPairsOption(rows: CooperationTopRow[]): Record<string, unknown> {
  const ordered = [...rows].reverse();
  const TOTAL_SERIES = '__total__';
  const forwardData = ordered.map((row) => ({
    value: row.firstToSecond,
    itemStyle: {
      color: CHART_COLORS[0],
      borderColor: CHART_SURFACE,
      borderWidth: 2,
      borderRadius: row.secondToFirst === 0 && row.firstToSecond > 0 ? [0, 4, 4, 0] : 0,
    },
  }));
  const backwardData = ordered.map((row) => ({
    value: row.secondToFirst,
    itemStyle: {
      color: CHART_COLORS[1],
      borderColor: CHART_SURFACE,
      borderWidth: 2,
      borderRadius: row.secondToFirst > 0 ? [0, 4, 4, 0] : 0,
    },
  }));
  return {
    animationDuration: 300,
    grid: { left: 4, right: 32, top: 44, bottom: 4, containLabel: true },
    tooltip: {
      trigger: 'axis',
      // 小程序无 DOM，canvas 仅支持 richText；HTML formatter 会原样显示标签。
      renderMode: 'richText',
      axisPointer: { type: 'shadow' },
      backgroundColor: '#ffffff',
      borderColor: '#e2e8f0',
      textStyle: { color: '#0f172a', fontSize: 11 },
      formatter: (params: unknown) => topPairsTooltip(params, ordered),
    },
    legend: {
      top: 0,
      left: 0,
      data: [FORWARD_NAME, BACKWARD_NAME],
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 14,
      textStyle: { color: '#475569', fontSize: 10 },
    },
    xAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: CHART_AXIS_TEXT, fontSize: 10 },
      axisLine: { show: false },
      axisTick: { show: false },
      splitLine: { lineStyle: { color: CHART_SPLIT_LINE } },
    },
    yAxis: {
      type: 'category',
      data: ordered.map((row) => row.pairLabel),
      axisLabel: {
        color: '#334155',
        fontSize: 10,
        lineHeight: 14,
        formatter: (value: string, index: number) => {
          const row = ordered[index];
          return row
            ? `${cooperationPlayerLabel(row.first)} ⇄\n${cooperationPlayerLabel(row.second)}`
            : value;
        },
      },
      axisLine: { lineStyle: { color: CHART_AXIS_LINE } },
      axisTick: { show: false },
    },
    series: [
      {
        name: FORWARD_NAME,
        type: 'bar',
        stack: 'pair',
        barMaxWidth: 14,
        // 系列色供图例/提示标记取色，与数据条 itemStyle 保持一致，避免落入 ECharts 默认色板。
        itemStyle: { color: CHART_COLORS[0] },
        emphasis: { focus: 'series' },
        data: forwardData,
      },
      {
        name: BACKWARD_NAME,
        type: 'bar',
        stack: 'pair',
        barMaxWidth: 14,
        itemStyle: { color: CHART_COLORS[1] },
        emphasis: { focus: 'series' },
        data: backwardData,
      },
      {
        // 透明占位段：仅用于在堆叠末端直接标注总数（方向值见 tooltip 与明细表）。
        name: TOTAL_SERIES,
        type: 'bar',
        stack: 'pair',
        barMaxWidth: 14,
        silent: true,
        itemStyle: { color: 'transparent' },
        tooltip: { show: false },
        label: {
          show: true,
          position: 'right',
          color: '#0f172a',
          fontWeight: 600,
          fontSize: 10,
          formatter: (params: { dataIndex: number }) =>
            String(ordered[params.dataIndex]?.total ?? ''),
        },
        data: ordered.map(() => 0),
      },
    ],
  };
}

interface TopPairsTooltipParam {
  dataIndex?: number;
  seriesName?: string;
  marker?: string;
}

function topPairsTooltip(params: unknown, rows: CooperationTopRow[]): string {
  const items = Array.isArray(params) ? (params as TopPairsTooltipParam[]) : [];
  const dataIndex = items[0]?.dataIndex;
  const row = dataIndex !== undefined ? rows[dataIndex] : undefined;
  if (!row) {
    return '';
  }
  // richText 模式不解析 HTML；用 ECharts 预置的 marker 富文本令牌着色，文案与 Web 一致。
  const markerOf = (name: string) =>
    items.find((item) => item.seriesName === name)?.marker ?? '';
  return [
    row.pairLabel,
    `${markerOf(FORWARD_NAME)}${FORWARD_NAME}：${row.firstToSecond}`,
    `${markerOf(BACKWARD_NAME)}${BACKWARD_NAME}：${row.secondToFirst}`,
    `总数：${row.total}`,
  ].join('\n');
}
