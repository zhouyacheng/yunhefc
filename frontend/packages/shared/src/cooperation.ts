/** 相互配合（助攻）统计（05 §3.24 COOP-01、02 §5.21）。 */

export interface CooperationPlayer {
  playerId: number;
  name: string;
  jersey: number | null;
  /** 行总计：该球员作为助攻者的全部助攻（含助攻外挂）。 */
  assists: number;
  /** 列总计：该球员作为进球者的全部被助攻进球（含外挂助攻）。 */
  assistedGoals: number;
}

export interface CooperationCell {
  fromPlayerId: number;
  toPlayerId: number;
  count: number;
}

export interface CooperationPair {
  firstPlayerId: number;
  secondPlayerId: number;
  total: number;
  firstToSecond: number;
  secondToFirst: number;
}

export interface CooperationView {
  players: CooperationPlayer[];
  cells: CooperationCell[];
  topPairs: CooperationPair[];
  /** 全部合格助攻事件数（含外挂→外挂）。 */
  totalAssists: number;
  /** 至少一方为外挂的合格助攻事件数。 */
  guestInvolvedAssists: number;
}

/** 矩阵分块：每块最多 11 行 × 11 列（复刻截图 11+3 布局）。 */
export const COOPERATION_BLOCK_SIZE = 11;
export const COOPERATION_EMPTY_TEXT = '暂无助攻配合数据';
export const COOPERATION_TOP_PAIR_EMPTY_TEXT = '暂无前 10 组合数据';

/** 球员展示名：「球衣号 姓名」，无号码只显姓名。 */
export function cooperationPlayerLabel(player: Pick<CooperationPlayer, 'name' | 'jersey'>): string {
  return player.jersey === null || player.jersey === undefined
    ? player.name
    : `${player.jersey} ${player.name}`;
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
  /** 对角（自己→自己）灰底空白。 */
  self: boolean;
  /** 展示文案：0 与对角均为空字符串。 */
  text: string;
  /** 热力档位（顺序单色由浅到深）；对角与 0 为 0。 */
  heat: CooperationHeatLevel;
}

export interface CooperationMatrixBlock {
  columns: CooperationPlayer[];
  rows: {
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
  /** 与 columns 对应的列总计（被助攻进球数）。 */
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

/**
 * 将 COOP-01 稀疏响应组装为分块矩阵、总计与前 10 组合视图；玩家顺序沿用接口排序
 * （行总计降序 → 列总计降序 → 球衣号升序 → ID）。
 */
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
        rows: rowPlayers.map((rowPlayer) => ({
          player: rowPlayer,
          label: cooperationPlayerLabel(rowPlayer),
          cells: columns.map((column) => {
            const self = rowPlayer.playerId === column.playerId;
            const count = self
              ? 0
              : (counts.get(rowPlayer.playerId)?.get(column.playerId) ?? 0);
            return {
              self,
              text: count > 0 ? String(count) : '',
              heat: self ? 0 : cooperationHeatLevel(count),
            };
          }),
        })),
      })),
    }),
  );
  const topRows: CooperationTopRow[] = view.topPairs.flatMap((pair) => {
    const first = playerById.get(pair.firstPlayerId);
    const second = playerById.get(pair.secondPlayerId);
    if (!first || !second) {
      return [];
    }
    const firstLabel = cooperationPlayerLabel(first);
    const secondLabel = cooperationPlayerLabel(second);
    return [
      {
        first,
        second,
        pairLabel: `${firstLabel} ⇄ ${secondLabel}`,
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
    totalAssists: view.totalAssists,
    guestHint: cooperationGuestHint(view.guestInvolvedAssists),
  };
}
