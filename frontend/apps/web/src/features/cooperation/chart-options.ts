/** C20 相互配合前 10 组合横向堆叠条形图（配色沿用球队看板分类色板：蓝/橙）。 */
import { cooperationPlayerLabel, type CooperationTopRow } from '@yunhefc/shared';
import type { EChartsCoreOption } from 'echarts/core';

import {
  CHART_AXIS_LINE,
  CHART_AXIS_TEXT,
  CHART_SERIES,
  CHART_SPLIT_LINE,
  CHART_SURFACE,
  CHART_TEXT_PRIMARY,
  CHART_TEXT_SECONDARY,
  type ChartAxisParam,
} from '../charts/theme';

const FORWARD_NAME = '→ 前者助攻后者';
const BACKWARD_NAME = '← 后者助攻前者';
const TOTAL_SERIES = '__total__';

export function cooperationTopPairsOption(rows: CooperationTopRow[]): EChartsCoreOption {
  // ECharts 类目轴自下而上，倒序后第 1 名位于顶部。
  const ordered = [...rows].reverse();
  // 每行按两方向拆分着色；仅堆叠最外端加 4px 圆角（单向组合圆角落在 → 段）。
  const forwardData = ordered.map((row) => ({
    value: row.firstToSecond,
    itemStyle: {
      color: CHART_SERIES[0],
      borderColor: CHART_SURFACE,
      borderWidth: 2,
      borderRadius: row.secondToFirst === 0 && row.firstToSecond > 0 ? [0, 4, 4, 0] : 0,
    },
  }));
  const backwardData = ordered.map((row) => ({
    value: row.secondToFirst,
    itemStyle: {
      color: CHART_SERIES[1],
      borderColor: CHART_SURFACE,
      borderWidth: 2,
      borderRadius: row.secondToFirst > 0 ? [0, 4, 4, 0] : 0,
    },
  }));
  return {
    animationDuration: 300,
    grid: { left: 8, right: 44, top: 36, bottom: 8, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow', shadowStyle: { color: 'rgba(15, 122, 77, 0.06)' } },
      backgroundColor: CHART_SURFACE,
      borderColor: CHART_AXIS_LINE,
      textStyle: { color: CHART_TEXT_PRIMARY, fontSize: 12 },
      formatter: (params: unknown) => topPairsTooltip(params, ordered),
    },
    legend: {
      top: 0,
      left: 0,
      data: [FORWARD_NAME, BACKWARD_NAME],
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 18,
      textStyle: { color: CHART_TEXT_SECONDARY, fontSize: 12 },
    },
    xAxis: {
      type: 'value',
      minInterval: 1,
      axisLabel: { color: CHART_AXIS_TEXT },
      axisLine: { show: false },
      axisTick: { show: false },
      splitLine: { lineStyle: { color: CHART_SPLIT_LINE } },
    },
    yAxis: {
      type: 'category',
      data: ordered.map((row) => row.pairLabel),
      axisLabel: {
        color: CHART_TEXT_SECONDARY,
        fontSize: 12,
        lineHeight: 16,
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
        barMaxWidth: 18,
        // 系列色供图例/提示标记取色，与数据条 itemStyle 保持一致，避免落入 ECharts 默认色板。
        itemStyle: { color: CHART_SERIES[0] },
        emphasis: { focus: 'series' },
        data: forwardData,
      },
      {
        name: BACKWARD_NAME,
        type: 'bar',
        stack: 'pair',
        barMaxWidth: 18,
        itemStyle: { color: CHART_SERIES[1] },
        emphasis: { focus: 'series' },
        data: backwardData,
      },
      {
        // 透明占位段：仅用于在堆叠末端直接标注总数（值为 1 个数字，方向值见 tooltip 与明细表）。
        name: TOTAL_SERIES,
        type: 'bar',
        stack: 'pair',
        barMaxWidth: 18,
        silent: true,
        itemStyle: { color: 'transparent' },
        tooltip: { show: false },
        label: {
          show: true,
          position: 'right',
          color: CHART_TEXT_PRIMARY,
          fontWeight: 600,
          fontSize: 12,
          formatter: (params: { dataIndex: number }) =>
            String(ordered[params.dataIndex]?.total ?? ''),
        },
        data: ordered.map(() => 0),
      },
    ],
  };
}

function escapeTooltipHtml(text: string): string {
  return text.replace(
    /[&<>"']/g,
    (ch) =>
      ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[ch] ?? ch,
  );
}

function topPairsTooltip(params: unknown, rows: CooperationTopRow[]): string {
  const items = Array.isArray(params) ? (params as ChartAxisParam[]) : [];
  const dataIndex = items[0]?.dataIndex;
  const row = dataIndex !== undefined ? rows[dataIndex] : undefined;
  if (!row) {
    return '';
  }
  const lineKey = (color: string, label: string, value: number) =>
    `<span style="display:inline-block;width:10px;height:2px;background:${color};vertical-align:middle;margin-right:6px"></span>${label}：<b>${value}</b>`;
  return [
    `<div style="margin-bottom:4px;color:${CHART_AXIS_TEXT}">${escapeTooltipHtml(row.pairLabel)}</div>`,
    `<div>${lineKey(CHART_SERIES[0], FORWARD_NAME, row.firstToSecond)}</div>`,
    `<div>${lineKey(CHART_SERIES[1], BACKWARD_NAME, row.secondToFirst)}</div>`,
    `<div style="margin-top:4px;border-top:1px solid ${CHART_SPLIT_LINE};padding-top:4px">总数：<b>${row.total}</b></div>`,
  ].join('');
}
