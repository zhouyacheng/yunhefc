import type { CooperationTopRow } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { CHART_SERIES } from '../charts/theme';
import { cooperationTopPairsOption } from './chart-options';

function topRow(label: string, firstToSecond: number, secondToFirst: number): CooperationTopRow {
  const person = { playerId: 1, name: label, jersey: 1, assists: 1, assistedGoals: 1 };
  return {
    first: person,
    second: { ...person, playerId: 2 },
    pairLabel: label,
    total: firstToSecond + secondToFirst,
    firstToSecond,
    secondToFirst,
  };
}

describe('cooperation chart options', () => {
  it('stacks both directions with top pair at the top and total label', () => {
    const option = cooperationTopPairsOption([
      topRow('11 高拉特 ⇄ 24 塔利斯卡', 5, 8),
      topRow('25 邹正 ⇄ 29 郜林', 5, 6),
    ]);
    const chart = option as unknown as {
      yAxis: { data: string[]; axisLabel: { formatter: (value: string, index: number) => string } };
      legend: { data: string[] };
      series: Array<{
        name: string;
        data: Array<{
          value: number;
          itemStyle: { color?: string; borderRadius: number | number[] };
        }>;
        itemStyle: { color?: string };
        stack: string;
        label?: { formatter: (params: { dataIndex: number }) => string };
      }>;
    };

    expect(chart.yAxis.data).toEqual(['25 邹正 ⇄ 29 郜林', '11 高拉特 ⇄ 24 塔利斯卡']);
    expect(chart.yAxis.axisLabel.formatter('', 0)).toBe(
      '1 25 邹正 ⇄ 29 郜林 ⇄\n1 25 邹正 ⇄ 29 郜林',
    );
    expect(chart.legend.data).toEqual(['→ 前者助攻后者', '← 后者助攻前者']);
    expect(chart.series[0]!.name).toBe('→ 前者助攻后者');
    expect(chart.series[0]!.itemStyle.color).toBe(CHART_SERIES[0]);
    expect(chart.series[1]!.itemStyle.color).toBe(CHART_SERIES[1]);
    expect(chart.series[0]!.itemStyle.color).toBe(chart.series[0]!.data[0]!.itemStyle.color);
    expect(chart.series[1]!.itemStyle.color).toBe(chart.series[1]!.data[0]!.itemStyle.color);
    expect(chart.series[0]!.stack).toBe('pair');
    expect(chart.series[0]!.data.map((item) => item.value)).toEqual([5, 5]);
    expect(chart.series[1]!.name).toBe('← 后者助攻前者');
    expect(chart.series[1]!.data.map((item) => item.value)).toEqual([6, 8]);
    expect(chart.series[2]!.label!.formatter({ dataIndex: 0 })).toBe('11');
    expect(chart.series[2]!.label!.formatter({ dataIndex: 1 })).toBe('13');
  });

  it('rounds the outer bar end for one-way pairs', () => {
    const option = cooperationTopPairsOption([topRow('单向组合', 4, 0)]);
    const chart = option as unknown as {
      series: Array<{ data: Array<{ itemStyle: { borderRadius: number | number[] } }> }>;
    };

    expect(chart.series[0]!.data[0]!.itemStyle.borderRadius).toEqual([0, 4, 4, 0]);
    expect(chart.series[1]!.data[0]!.itemStyle.borderRadius).toBe(0);
  });

  it('formats tooltip with escaped pair label, direction counts and total', () => {
    const option = cooperationTopPairsOption([topRow('甲<b>&"x" ⇄ 乙', 5, 8)]);
    const formatter = (
      option as unknown as {
        tooltip: { formatter: (params: unknown) => string };
      }
    ).tooltip.formatter;
    const html = formatter([
      { dataIndex: 0, seriesName: '→ 前者助攻后者', value: 5, marker: '' },
      { dataIndex: 0, seriesName: '← 后者助攻前者', value: 8, marker: '' },
    ]);

    expect(html).toContain('甲&lt;b&gt;&amp;&quot;x&quot; ⇄ 乙');
    expect(html).not.toContain('甲<b>');
    expect(html).toContain('→ 前者助攻后者：<b>5</b>');
    expect(html).toContain('← 后者助攻前者：<b>8</b>');
    expect(html).toContain('总数：<b>13</b>');
  });
});
