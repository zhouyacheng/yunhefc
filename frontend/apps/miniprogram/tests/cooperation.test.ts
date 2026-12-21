import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it } from 'vitest';

import type { CooperationView } from '../miniprogram/types/api';
import { CHART_COLORS } from '../miniprogram/utils/chart-theme';
import {
  buildCooperationBoard,
  buildCooperationTopPairsOption,
  cooperationGuestHint,
  cooperationHeatLevel,
  cooperationPlayerLabel,
} from '../miniprogram/utils/cooperation';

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

describe('cooperation (miniprogram)', () => {
  it('builds a blocked matrix with blanks, diagonal and totals', () => {
    const board = buildCooperationBoard(view());

    expect(board.hasData).toBe(true);
    expect(board.guestHint).toBe(
      '另有 1 次助攻涉及外挂球员，已计入对应球员总计，不在矩阵与前 10 名球员中展示',
    );
    const block = board.rowChunks[0]!.blocks[0]!;
    expect(block.rows[0]!.label).toBe('11 高拉特');
    expect(block.rows[0]!.cells.map((cell) => cell.text)).toEqual(['', '2', '']);
    expect(block.rows[0]!.cells.map((cell) => cell.heat)).toEqual([0, 1, 0]);
    expect(block.rows[0]!.cells[1]!.heatClass).toBe('cooperation-cell--heat-1');
    expect(block.rows[0]!.cells[0]!.self).toBe(true);
    expect(block.rows[2]!.label).toBe('无号');
    expect(board.columnChunks[0]!.totals).toEqual([1, 2, 0]);
    expect(board.totalAssists).toBe(4);
    expect(board.topRows[0]).toMatchObject({
      pairLabel: '11 高拉特 ⇄ 24 塔利斯卡',
      total: 3,
      firstToSecond: 2,
      secondToFirst: 1,
    });
  });

  it('marks tall chart when top pairs reach six rows', () => {
    const players = Array.from({ length: 7 }, (_, index) =>
      player(index + 1, `球员${index + 1}`, index + 1),
    );
    const pairs = (count: number) =>
      Array.from({ length: count }, (_, index) => ({
        firstPlayerId: 1,
        secondPlayerId: index + 2,
        total: count - index,
        firstToSecond: count - index,
        secondToFirst: 0,
      }));

    expect(
      buildCooperationBoard(view({ players, cells: [], topPairs: pairs(5) })).tallChart,
    ).toBe(false);
    expect(
      buildCooperationBoard(view({ players, cells: [], topPairs: pairs(6) })).tallChart,
    ).toBe(true);
  });

  it('splits players into 11x11 blocks', () => {
    const players = Array.from({ length: 14 }, (_, index) =>
      player(index + 1, `球员${index + 1}`, index + 1, 14 - index, 14 - index),
    );
    const board = buildCooperationBoard(view({ players, cells: [], topPairs: [] }));

    expect(board.rowChunks).toHaveLength(2);
    expect(board.rowChunks[0]!.blocks).toHaveLength(2);
    expect(board.columnChunks.map((item) => item.columns.length)).toEqual([11, 3]);
  });

  it('builds stacked top pair chart option with top pair last on category axis', () => {
    const board = buildCooperationBoard(view());
    const option = buildCooperationTopPairsOption(board.topRows) as {
      yAxis: { data: string[]; axisLabel: { formatter: (value: string, index: number) => string } };
      series: Array<{
        name: string;
        data: Array<{ value: number; itemStyle: { color?: string; borderRadius: number | number[] } }>;
        itemStyle: { color?: string };
        stack: string;
      }>;
    };

    expect(option.yAxis.data).toEqual(['11 高拉特 ⇄ 24 塔利斯卡']);
    expect(option.yAxis.axisLabel.formatter('', 0)).toBe('11 高拉特 ⇄\n24 塔利斯卡');
    expect(option.series.slice(0, 2).map((item) => item.name)).toEqual([
      '→ 前者助攻后者',
      '← 后者助攻前者',
    ]);
    expect(option.series[0]!.itemStyle.color).toBe(CHART_COLORS[0]);
    expect(option.series[1]!.itemStyle.color).toBe(CHART_COLORS[1]);
    expect(option.series[0]!.itemStyle.color).toBe(option.series[0]!.data[0]!.itemStyle.color);
    expect(option.series[1]!.itemStyle.color).toBe(option.series[1]!.data[0]!.itemStyle.color);
    expect(option.series[0]!.stack).toBe('pair');
    expect(option.series[0]!.data.map((item) => item.value)).toEqual([2]);
    expect(option.series[1]!.data.map((item) => item.value)).toEqual([1]);
    expect(option.series).toHaveLength(3);
    expect(option.series[2]!.name).toBe('__total__');
    expect(option.series[1]!.data[0]!.itemStyle.borderRadius).toEqual([0, 4, 4, 0]);
  });

  it('formats tooltip as rich text without HTML tags', () => {
    const board = buildCooperationBoard(
      view({
        topPairs: [
          { firstPlayerId: 1, secondPlayerId: 2, total: 3, firstToSecond: 2, secondToFirst: 1 },
          { firstPlayerId: 1, secondPlayerId: 3, total: 2, firstToSecond: 2, secondToFirst: 0 },
        ],
      }),
    );
    const option = buildCooperationTopPairsOption(board.topRows) as {
      tooltip: {
        renderMode: string;
        formatter: (params: unknown) => string;
      };
      series: Array<{ name: string }>;
    };
    const forwardName = option.series[0]!.name;
    const backwardName = option.series[1]!.name;

    expect(option.tooltip.renderMode).toBe('richText');
    const format = (dataIndex: number) =>
      option.tooltip.formatter([
        { dataIndex, seriesName: forwardName, marker: '{__fwd|}  ' },
        { dataIndex, seriesName: backwardName, marker: '{__bwd|}  ' },
      ]);

    // 类目轴自下而上：第 1 名在 dataIndex=1，第 2 名在 dataIndex=0。
    const topRowText = format(1);
    expect(topRowText).toBe(
      [
        '11 高拉特 ⇄ 24 塔利斯卡',
        `{__fwd|}  ${forwardName}：2`,
        `{__bwd|}  ${backwardName}：1`,
        '总数：3',
      ].join('\n'),
    );
    expect(topRowText).not.toMatch(/<[a-z/]/i);
    expect(format(0)).toBe(
      [
        '11 高拉特 ⇄ 无号',
        `{__fwd|}  ${forwardName}：2`,
        `{__bwd|}  ${backwardName}：0`,
        '总数：2',
      ].join('\n'),
    );
  });

  it('rounds the outer bar end for one-way pairs', () => {
    const board = buildCooperationBoard(
      view({
        topPairs: [
          { firstPlayerId: 1, secondPlayerId: 2, total: 4, firstToSecond: 4, secondToFirst: 0 },
        ],
      }),
    );
    const option = buildCooperationTopPairsOption(board.topRows) as {
      series: Array<{ data: Array<{ itemStyle: { borderRadius: number | number[] } }> }>;
    };

    expect(option.series[0]!.data[0]!.itemStyle.borderRadius).toEqual([0, 4, 4, 0]);
    expect(option.series[1]!.data[0]!.itemStyle.borderRadius).toBe(0);
  });

  it('maps cell counts to five heat levels', () => {
    expect([0, 2, 3, 9, 10].map(cooperationHeatLevel)).toEqual([0, 1, 2, 3, 4]);
  });

  it('formats labels and hides guest hint when zero', () => {
    expect(cooperationPlayerLabel({ name: '梅方', jersey: 3 })).toBe('3 梅方');
    expect(cooperationPlayerLabel({ name: '梅方', jersey: null })).toBe('梅方');
    expect(cooperationGuestHint(0)).toBeNull();
  });
});


describe('cooperation page wxml', () => {
  const wxml = readFileSync(
    fileURLToPath(
      new URL('../miniprogram/packageDashboard/pages/cooperation/index.wxml', import.meta.url),
    ),
    'utf8',
  );

  it('renders guest hint before empty state and aligns matrix corner headers', () => {
    expect(wxml.indexOf('board.guestHint')).toBeGreaterThan(-1);
    expect(wxml.indexOf('board.guestHint')).toBeLessThan(wxml.indexOf('!board.hasData'));
    expect(wxml).toContain('cooperation-corner');
    expect(wxml).toContain('wx:key="pairLabel"');
    expect(wxml).toContain('cell.heatClass');
    expect(wxml).toContain('cooperation-rank');
    expect(wxml).toContain('已结束比赛的相互配合统计，排除进球无助攻数据');
    expect(wxml).toContain('相互配合前 10 名球员');
    expect(wxml).toContain('暂无前 10 组合数据');
    expect(wxml).toContain('cooperation-chart--tall');
    expect(wxml).toContain('cooperation-fixed');
    expect(wxml).toContain('cooperation-fixed-cells');
    expect(wxml).toContain('cooperation-fixed-band');
    expect(wxml.indexOf('cooperation-fixed')).toBeLessThan(
      wxml.indexOf('cooperation-block-scroll'),
    );
    expect(wxml.slice(0, wxml.indexOf('cooperation-block-scroll'))).toContain(
      'cooperation-row-label',
    );
  });
});

describe('cooperation page chart init', () => {
  const page = readFileSync(
    fileURLToPath(
      new URL('../miniprogram/packageDashboard/pages/cooperation/index.ts', import.meta.url),
    ),
    'utf8',
  );

  it('组件挂载较慢时短暂重试并在卸载时清理定时器', () => {
    expect(page).toContain('CHART_INIT_MAX_RETRIES');
    expect(page).toContain('clearChartRetry');
    expect(page).toContain('this.initChart(retry + 1)');
  });
});
