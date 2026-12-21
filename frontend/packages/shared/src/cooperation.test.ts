import { describe, expect, it } from 'vitest';

import {
  buildCooperationBoard,
  cooperationGuestHint,
  cooperationHeatLevel,
  cooperationPlayerLabel,
  type CooperationView,
} from './cooperation';

function player(id: number, name: string, jersey: number | null, assists = 0, assisted = 0) {
  return { playerId: id, name, jersey, assists, assistedGoals: assisted };
}

function view(overrides: Partial<CooperationView> = {}): CooperationView {
  return {
    players: [player(1, '高拉特', 11, 2, 1), player(2, '塔利斯卡', 24, 1, 2), player(3, '无号', null)],
    cells: [
      { fromPlayerId: 1, toPlayerId: 2, count: 2 },
      { fromPlayerId: 2, toPlayerId: 1, count: 1 },
    ],
    topPairs: [
      { firstPlayerId: 1, secondPlayerId: 2, total: 3, firstToSecond: 2, secondToFirst: 1 },
    ],
    totalAssists: 4,
    guestInvolvedAssists: 1,
    ...overrides,
  };
}

describe('cooperation', () => {
  it('builds a blocked matrix with blanks, diagonal and totals', () => {
    const board = buildCooperationBoard(view());

    expect(board.hasData).toBe(true);
    expect(board.guestHint).toBe(
      '另有 1 次助攻涉及外挂球员，已计入对应球员总计，不在矩阵与前 10 名球员中展示',
    );
    expect(board.rowChunks).toHaveLength(1);
    const block = board.rowChunks[0]!.blocks[0]!;
    expect(block.columns.map((c) => c.playerId)).toEqual([1, 2, 3]);
    expect(block.rows[0]!.label).toBe('11 高拉特');
    expect(block.rows[0]!.cells.map((c) => c.text)).toEqual(['', '2', '']);
    expect(block.rows[0]!.cells.map((c) => c.heat)).toEqual([0, 1, 0]);
    expect(block.rows[0]!.cells[0]!.self).toBe(true);
    expect(block.rows[1]!.cells[0]!.text).toBe('1');
    expect(block.rows[2]!.label).toBe('无号');
    expect(board.columnChunks[0]!.totals).toEqual([1, 2, 0]);
    expect(board.totalAssists).toBe(4);
  });

  it('splits players into 11x11 blocks like the screenshot', () => {
    const players = Array.from({ length: 14 }, (_, index) =>
      player(index + 1, `球员${index + 1}`, index + 1, 14 - index, 14 - index),
    );
    const board = buildCooperationBoard(view({ players, cells: [], topPairs: [] }));

    expect(board.rowChunks).toHaveLength(2);
    expect(board.rowChunks[0]!.rowPlayers).toHaveLength(11);
    expect(board.rowChunks[1]!.rowPlayers).toHaveLength(3);
    expect(board.rowChunks[0]!.blocks).toHaveLength(2);
    expect(board.rowChunks[0]!.blocks[0]!.columns).toHaveLength(11);
    expect(board.rowChunks[0]!.blocks[1]!.columns).toHaveLength(3);
    expect(board.columnChunks.map((chunk) => chunk.columns.length)).toEqual([11, 3]);
  });

  it('maps top pairs with labels and direction counts', () => {
    const board = buildCooperationBoard(view());

    expect(board.topRows).toHaveLength(1);
    expect(board.topRows[0]).toMatchObject({
      pairLabel: '11 高拉特 ⇄ 24 塔利斯卡',
      total: 3,
      firstToSecond: 2,
      secondToFirst: 1,
    });
  });

  it('drops unknown top pair players and reports empty view', () => {
    const board = buildCooperationBoard(
      view({
        players: [],
        cells: [],
        topPairs: [{ firstPlayerId: 9, secondPlayerId: 8, total: 1, firstToSecond: 1, secondToFirst: 0 }],
        totalAssists: 1,
      }),
    );

    expect(board.hasData).toBe(false);
    expect(board.rowChunks).toEqual([]);
    expect(board.topRows).toEqual([]);
  });

  it('keeps guest hint when only guest events exist', () => {
    const board = buildCooperationBoard(
      view({
        players: [],
        cells: [],
        topPairs: [],
        totalAssists: 2,
        guestInvolvedAssists: 2,
      }),
    );

    expect(board.hasData).toBe(false);
    expect(board.guestHint).toContain('另有 2 次助攻涉及外挂球员');
  });

  it('maps cell counts to five heat levels', () => {
    expect([0, -1, 1, 2, 3, 5, 6, 9, 10, 30].map(cooperationHeatLevel)).toEqual([
      0, 0, 1, 1, 2, 2, 3, 3, 4, 4,
    ]);
  });

  it('formats player labels and hides guest hint when zero', () => {
    expect(cooperationPlayerLabel({ name: '梅方', jersey: 3 })).toBe('3 梅方');
    expect(cooperationPlayerLabel({ name: '梅方', jersey: null })).toBe('梅方');
    expect(cooperationGuestHint(0)).toBeNull();
  });
});
