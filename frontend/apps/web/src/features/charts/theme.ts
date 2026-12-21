/** Web ECharts 图表共用主题：分类色板与坐标轴/提示框配色（C19、C20 共用）。 */

export const CHART_SERIES = ['#2a78d6', '#eb6834', '#1baf7a', '#eda100'] as const;
export const CHART_AXIS_TEXT = '#64748b';
export const CHART_AXIS_LINE = '#e2e8f0';
export const CHART_SPLIT_LINE = '#eef2f7';
export const CHART_SURFACE = '#ffffff';
export const CHART_TEXT_PRIMARY = '#0f172a';
export const CHART_TEXT_SECONDARY = '#475569';

/** ECharts axis tooltip 回调参数的最小形状（dashboard/cooperation 共用）。 */
export interface ChartAxisParam {
  axisValueLabel?: string;
  dataIndex?: number;
  seriesName?: string;
  value?: number;
  marker?: string;
}

