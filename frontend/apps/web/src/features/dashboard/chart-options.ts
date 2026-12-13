/** C19 球队看板 ECharts 配置；配色取自已验证的分类色板（蓝/橙/青/黄），仅按固定顺序使用。 */
import type { TeamDashboard } from '@yunhefc/shared';
import {
  dashboardMatchLabel,
  dashboardMonthTick,
  dashboardSeasonTick,
  formatAmount,
  positionText,
} from '@yunhefc/shared';
import type { EChartsCoreOption } from 'echarts/core';

const SERIES = ['#2a78d6', '#eb6834', '#1baf7a', '#eda100'] as const;
const AXIS_TEXT = '#64748b';
const AXIS_LINE = '#e2e8f0';
const SPLIT_LINE = '#eef2f7';
const SURFACE = '#ffffff';
const LEGEND = {
  bottom: 0,
  icon: 'circle',
  itemWidth: 8,
  itemHeight: 8,
  textStyle: { color: AXIS_TEXT },
} as const;

function categoryAxis(labels: string[]) {
  return {
    type: 'category' as const,
    data: labels,
    axisLabel: { color: AXIS_TEXT },
    axisLine: { lineStyle: { color: AXIS_LINE } },
    axisTick: { show: false },
  };
}

function valueAxis(extra: Record<string, unknown> = {}) {
  return {
    type: 'value' as const,
    minInterval: 1,
    axisLabel: { color: AXIS_TEXT },
    splitLine: { lineStyle: { color: SPLIT_LINE } },
    ...extra,
  };
}

function base(labels: string[]): EChartsCoreOption {
  return {
    animationDuration: 300,
    grid: { left: 8, right: 8, top: 16, bottom: 34, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: LEGEND,
    xAxis: categoryAxis(labels),
  };
}

export function positionPieOption(view: TeamDashboard): EChartsCoreOption {
  return {
    tooltip: { trigger: 'item', formatter: '{b}：{c} 人（{d}%）' },
    legend: LEGEND,
    series: [
      {
        type: 'pie',
        radius: ['48%', '70%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: true,
        itemStyle: { borderColor: SURFACE, borderWidth: 2 },
        label: { color: '#0f172a', formatter: '{b}\n{c} 人' },
        labelLine: { length: 10, length2: 8 },
        data: view.positions.map((row, index) => ({
          name: positionText(row.position),
          value: row.count,
          itemStyle: { color: SERIES[index] },
        })),
      },
    ],
  };
}

function goalsAssistsBarOption(
  labels: string[],
  rows: ReadonlyArray<{ goals: number; assists: number }>,
): EChartsCoreOption {
  return {
    ...base(labels),
    yAxis: valueAxis(),
    series: [
      {
        name: '进球',
        type: 'bar',
        barMaxWidth: 14,
        itemStyle: { color: SERIES[0], borderRadius: [4, 4, 0, 0] },
        data: rows.map((row) => row.goals),
      },
      {
        name: '助攻',
        type: 'bar',
        barMaxWidth: 14,
        itemStyle: { color: SERIES[1], borderRadius: [4, 4, 0, 0] },
        data: rows.map((row) => row.assists),
      },
    ],
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: unknown) => axisTooltip(params),
    },
  };
}

export function goalsAssistsOption(view: TeamDashboard): EChartsCoreOption {
  return goalsAssistsBarOption(
    view.seasonGoalsAssists.map((row) => dashboardSeasonTick(row.season)),
    view.seasonGoalsAssists,
  );
}

export function monthlyGoalsAssistsOption(view: TeamDashboard): EChartsCoreOption {
  return goalsAssistsBarOption(
    view.monthlyGoalsAssists.map((row) => dashboardMonthTick(row.month)),
    view.monthlyGoalsAssists,
  );
}

export function registrationsOption(view: TeamDashboard): EChartsCoreOption {
  const rows = view.matchRegistrations;
  return {
    animationDuration: 300,
    grid: { left: 8, right: 8, top: 16, bottom: 54, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: unknown) => registrationTooltip(params, rows),
    },
    legend: LEGEND,
    xAxis: {
      type: 'category',
      data: rows.map(dashboardMatchLabel),
      axisLabel: { color: AXIS_TEXT, rotate: rows.length > 8 ? 38 : 0 },
      axisLine: { lineStyle: { color: AXIS_LINE } },
      axisTick: { show: false },
    },
    yAxis: valueAxis(),
    series: [
      {
        name: '正式',
        type: 'bar',
        stack: 'total',
        barMaxWidth: 18,
        itemStyle: { color: SERIES[0], borderColor: SURFACE, borderWidth: 2 },
        data: rows.map((row) => row.formalCount),
      },
      {
        name: '外挂',
        type: 'bar',
        stack: 'total',
        barMaxWidth: 18,
        itemStyle: {
          color: SERIES[1],
          borderColor: SURFACE,
          borderWidth: 2,
          borderRadius: [4, 4, 0, 0],
        },
        data: rows.map((row) => row.guestCount),
      },
    ],
  };
}

export function regionBarOption(view: TeamDashboard): EChartsCoreOption {
  const rows = [...view.regions].reverse();
  return {
    animationDuration: 300,
    grid: { left: 8, right: 16, top: 8, bottom: 8, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: unknown) => axisTooltip(params),
    },
    xAxis: valueAxis(),
    yAxis: {
      type: 'category',
      data: rows.map((row) => row.regionLabel),
      axisLabel: { color: AXIS_TEXT },
      axisLine: { lineStyle: { color: AXIS_LINE } },
      axisTick: { show: false },
    },
    series: [
      {
        name: '球员',
        type: 'bar',
        barMaxWidth: 14,
        itemStyle: { color: SERIES[0], borderRadius: [0, 4, 4, 0] },
        data: rows.map((row) => row.count),
      },
    ],
  };
}

export function ledgerOption(view: TeamDashboard): EChartsCoreOption {
  const months = view.ledgerMonthly.map((row) => row.month);
  return {
    ...base(months.map(dashboardMonthTick)),
    yAxis: valueAxis({
      minInterval: undefined,
      axisLabel: { color: AXIS_TEXT, formatter: (value: number) => formatAmount(value) },
    }),
    series: [
      {
        name: '收入',
        type: 'bar',
        barMaxWidth: 14,
        itemStyle: { color: SERIES[0], borderRadius: [4, 4, 0, 0] },
        data: view.ledgerMonthly.map((row) => row.income),
      },
      {
        name: '支出',
        type: 'bar',
        barMaxWidth: 14,
        itemStyle: { color: SERIES[1], borderRadius: [4, 4, 0, 0] },
        data: view.ledgerMonthly.map((row) => row.expense),
      },
    ],
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params: unknown) => ledgerTooltip(params),
    },
  };
}

interface AxisParam {
  axisValueLabel?: string;
  dataIndex?: number;
  seriesName?: string;
  value?: number;
  marker?: string;
}

function axisTooltip(params: unknown): string {
  const rows = Array.isArray(params) ? (params as AxisParam[]) : [];
  const title = rows[0]?.axisValueLabel ?? '';
  const lines = rows.map((row) => `${row.marker ?? ''}${row.seriesName}：${row.value ?? 0}`);
  return [title, ...lines].join('<br/>');
}

function registrationTooltip(params: unknown, rows: TeamDashboard['matchRegistrations']): string {
  const items = Array.isArray(params) ? (params as AxisParam[]) : [];
  const match = items[0]?.dataIndex !== undefined ? rows[items[0].dataIndex] : undefined;
  if (!match) {
    return axisTooltip(params);
  }
  const lines = items.map((row) => `${row.marker ?? ''}${row.seriesName}：${row.value ?? 0} 人`);
  return [match.title, match.startAt.slice(0, 10), ...lines].join('<br/>');
}

function ledgerTooltip(params: unknown): string {
  const rows = Array.isArray(params) ? (params as AxisParam[]) : [];
  const title = rows[0]?.axisValueLabel ?? '';
  const lines = rows.map(
    (row) => `${row.marker ?? ''}${row.seriesName}：¥${formatAmount(Number(row.value ?? 0))}`,
  );
  return [title, ...lines].join('<br/>');
}
