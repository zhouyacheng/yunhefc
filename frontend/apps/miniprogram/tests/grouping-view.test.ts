import { describe, expect, it } from 'vitest';

import type { GroupingView, MatchSummary } from '../miniprogram/types/api';
import { buildGroupingBoard, groupingSummaryOf } from '../miniprogram/utils/grouping-view';

function match(): Pick<MatchSummary, 'homeTeamName' | 'awayTeamName'> {
  return { homeTeamName: '橙队', awayTeamName: '兰队' };
}

const grouping: GroupingView = {
  savedAt: '2026-12-06T12:00:00+08:00',
  diff: 0.5,
  warnings: ['门将人数不均衡'],
  strategy: 1,
  strategyLabel: 'POSITION_BALANCED',
  teams: {
    A: [
      { playerId: 1, name: '甲', jersey: 1, position: 0, finalScore: 6, captain: true },
      { playerId: 2, name: '乙', jersey: 2, position: 2, finalScore: 5, captain: false },
    ],
    B: [{ playerId: 3, name: '丙', jersey: 3, position: 2, finalScore: 5.5, captain: true }],
  },
};

describe('buildGroupingBoard', () => {
  it('builds saved A/B columns with labels, scores and distribution', () => {
    const board = buildGroupingBoard(grouping, match());

    expect(board.hasGrouping).toBe(true);
    expect(board.statusText).toBe('已保存');
    expect(board.strategyText).toBe('按位置均衡');
    expect(board.diffText).toBe('0.50');
    expect(board.warnings).toEqual(['门将人数不均衡']);
    expect(board.columns.map((column) => column.label)).toEqual(['A 队 · 橙队', 'B 队 · 兰队']);
    expect(board.columns.map((column) => column.teamName)).toEqual(['橙队', '兰队']);
    expect(board.columns[0].totalText).toBe('11.00');
    expect(board.columns[0].buckets[0].players[0]).toMatchObject({
      label: '甲 #1 · 门将',
      captain: true,
      scoreText: '6.00',
      clickable: true,
    });
    expect(board.columns[0].buckets[2].players[0].captain).toBe(false);
    expect(board.columns[1].buckets[2].players[0].captain).toBe(true);
    expect(board.columns[0].buckets[0].players[0].stars).toHaveLength(5);
    expect(board.columns[1].buckets[2].players[0].stars.map((star) => star.part)).toEqual([
      'full',
      'full',
      'full',
      'full',
      'full',
    ]);
    expect(board.distribution[2]).toMatchObject({ label: '中场', a: 1, b: 1 });
  });

  it('marks guest grouping players as non-clickable', () => {
    const board = buildGroupingBoard(grouping, match(), new Set([3]));

    expect(board.columns[0].buckets[0].players[0].clickable).toBe(true);
    expect(board.columns[1].buckets[2].players[0].clickable).toBe(false);
  });

  it('guest list unresolved marks every player as non-clickable', () => {
    const board = buildGroupingBoard(grouping, match(), null);

    expect(board.columns[0].buckets[0].players[0].clickable).toBe(false);
    expect(board.columns[1].buckets[2].players[0].clickable).toBe(false);
  });

  it('hides unsaved draft and handles empty grouping', () => {
    const draft = buildGroupingBoard(
      {
        ...grouping,
        savedAt: null,
        fixedGroups: {
          A: [{ id: 1, groupNo: 1, name: '一组' }],
          B: [],
        },
        fills: [
          {
            playerId: 9,
            name: '补位',
            position: 2,
            positionLabel: '中场',
            groupNo: 'A',
            reason: '位置补位',
          },
        ],
      },
      match(),
    );
    expect(draft).toMatchObject({
      hasGrouping: false,
      statusText: '尚未生成',
      strategyText: '',
      diffText: '0.00',
      sideRefs: [],
      fills: [],
      warnings: [],
    });
    expect(draft.columns.map((column) => column.totalText)).toEqual(['0.00', '0.00']);
    const empty = buildGroupingBoard(
      { ...grouping, teams: { A: [], B: [] }, savedAt: null },
      match(),
    );
    expect(empty).toMatchObject({
      hasGrouping: false,
      statusText: '尚未生成',
      strategyText: '',
      diffText: '0.00',
    });
    expect(empty.columns.map((column) => column.totalText)).toEqual(['0.00', '0.00']);
    const savedEmpty = buildGroupingBoard({ ...grouping, teams: { A: [], B: [] } }, match());
    expect(savedEmpty).toMatchObject({
      hasGrouping: false,
      statusText: '尚未生成',
      strategyText: '',
      diffText: '0.00',
      sideRefs: [],
      fills: [],
      warnings: [],
    });
    expect(savedEmpty.columns.map((column) => column.totalText)).toEqual(['0.00', '0.00']);
    expect(
      buildGroupingBoard({ ...grouping, strategy: 0, strategyLabel: 'STAR_BALANCED' }, match())
        .strategyText,
    ).toBe('按球员星级均衡');
    expect(buildGroupingBoard({ ...grouping, strategy: null }, match()).strategyText).toBe('');
  });

  it('shows side fixed groups and auto-fill sources for strategy 2', () => {
    const board = buildGroupingBoard(
      {
        ...grouping,
        strategy: 2,
        strategyLabel: 'FIXED_GROUPS',
        fixedGroups: {
          A: [
            { id: 1, groupNo: 1, name: '一组' },
            { id: 5, groupNo: 5, name: '五组' },
          ],
          B: [{ id: 2, groupNo: 2, name: '二组' }],
        },
        fills: [
          {
            playerId: 9,
            name: '张三',
            position: 3,
            positionLabel: '前锋',
            groupNo: 'B',
            reason: 'POSITION_MATCH',
          },
          {
            playerId: 10,
            name: '李四',
            position: 2,
            positionLabel: '中场',
            groupNo: 'A',
            reason: 'LEAST_FILLED',
          },
        ],
      },
      match(),
    );

    expect(board.strategyText).toBe('按固定小组');
    expect(board.sideRefs).toEqual(['A = 一组 + 五组', 'B = 二组']);
    expect(board.fills).toEqual(['B：张三（前锋 · 位置补位）', 'A：李四（中场 · 较少补入）']);
  });

  it('keeps side refs and fills empty for strategies 0/1', () => {
    expect(buildGroupingBoard(grouping, match()).sideRefs).toEqual([]);
    expect(buildGroupingBoard(grouping, match()).fills).toEqual([]);
  });
});

describe('groupingSummaryOf', () => {
  it('defaults to 0.00 and home/away fallback names when the board is missing', () => {
    expect(groupingSummaryOf(null, null)).toEqual({
      aTotalText: '0.00',
      aTeamName: '主队',
      bTotalText: '0.00',
      bTeamName: '客队',
      diffText: '0.00',
    });
    expect(groupingSummaryOf(null, { homeTeamName: '橙队', awayTeamName: '' })).toEqual({
      aTotalText: '0.00',
      aTeamName: '橙队',
      bTotalText: '0.00',
      bTeamName: '客队',
      diffText: '0.00',
    });
  });

  it('reuses totals and names from an existing board', () => {
    const board = buildGroupingBoard(grouping, match());
    expect(groupingSummaryOf(board, match())).toEqual({
      aTotalText: '11.00',
      aTeamName: '橙队',
      bTotalText: '5.50',
      bTeamName: '兰队',
      diffText: '0.50',
    });
  });
});
