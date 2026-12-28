// M21 球队看板：MP21 门禁、摘要与 ECharts 配置（02 §5.20、05 §3.22 DBD-01）。
// 小程序不依赖 workspace 包，展示口径与 Web features/dashboard 保持同值。
import type {
  AuthUser,
  DashboardChartVisibility,
  DashboardMemberCounts,
  TeamDashboard,
} from '../types/api';
import {
  CHART_AXIS_LINE,
  CHART_AXIS_TEXT,
  CHART_COLORS,
  CHART_SPLIT_LINE,
  CHART_SURFACE,
} from './chart-theme';
import { ledgerAmountText } from './ledger-view';
import { DASHBOARD_VIEW_ANY, hasPermission, isPending } from './permissions';
import { positionText } from './presentation';

// 与 shared/src/dashboard.ts 同口径：空态只看 6 张图表（不含人员统计），缺失按展示处理。
const DASHBOARD_EMPTY_STATE_KEYS = [
  'positions',
  'goals',
  'monthlyGoals',
  'registrations',
  'regions',
  'ledger',
] as const;

export type DashboardAccessState = 'guest' | 'pending' | 'blocked' | 'ok';

export function dashboardAccessState(
  user: AuthUser | null | undefined,
  permissions: readonly string[] | null | undefined,
): DashboardAccessState {
  if (!user) {
    return 'guest';
  }
  if (isPending(user.status)) {
    return 'pending';
  }
  return hasPermission(permissions, DASHBOARD_VIEW_ANY) ? 'ok' : 'blocked';
}

/** MP06 首页入口可见性：仅持 dashboard:view:any 的正式球员与管理员（P-210）。 */
export function dashboardVisible(
  user: AuthUser | null | undefined,
  permissions: readonly string[] | null | undefined,
): boolean {
  return dashboardAccessState(user, permissions) === 'ok';
}

export interface DashboardBoardView {
  windowText: string;
  charts: DashboardChartVisibility;
  anyChart: boolean;
  showMembers: boolean;
  members: DashboardMemberCounts;
  playerCount: number;
  regionCount: number;
  matchCount: number;
  totalGoals: number;
  totalAssists: number;
  monthlyGoals: number;
  monthlyAssists: number;
  totalFormal: number;
  totalGuest: number;
  incomeText: string;
  expenseText: string;
}

export function buildDashboardBoard(view: TeamDashboard): DashboardBoardView {
  const season = sumGoalsAssists(view.seasonGoalsAssists);
  const monthly = sumGoalsAssists(view.monthlyGoalsAssists);
  return {
    windowText: `${view.window.fromMonth} 至 ${view.window.toMonth}`,
    charts: view.charts,
    anyChart: DASHBOARD_EMPTY_STATE_KEYS.some((key) => view.charts[key] !== false),
    showMembers: view.charts.members !== false,
    members: view.members,
    playerCount: view.positions.reduce((sum, row) => sum + row.count, 0),
    regionCount: view.regions.length,
    matchCount: view.matchRegistrations.length,
    totalGoals: season.goals,
    totalAssists: season.assists,
    monthlyGoals: monthly.goals,
    monthlyAssists: monthly.assists,
    totalFormal: view.matchRegistrations.reduce((sum, row) => sum + row.formalCount, 0),
    totalGuest: view.matchRegistrations.reduce((sum, row) => sum + row.guestCount, 0),
    incomeText: `¥${ledgerAmountText(
      view.ledgerMonthly.reduce((sum, row) => sum + row.income, 0),
    )}`,
    expenseText: `¥${ledgerAmountText(
      view.ledgerMonthly.reduce((sum, row) => sum + row.expense, 0),
    )}`,
  };
}

function sumGoalsAssists(
  rows: ReadonlyArray<{ goals: number; assists: number }>,
): { goals: number; assists: number } {
  return rows.reduce(
    (sum, row) => ({ goals: sum.goals + row.goals, assists: sum.assists + row.assists }),
    { goals: 0, assists: 0 },
  );
}

const LEGEND = {
  bottom: 0,
  icon: 'circle',
  itemWidth: 8,
  itemHeight: 8,
  textStyle: { color: CHART_AXIS_TEXT },
};

function monthTick(month: string): string {
  return `${Number(month.split('-')[1])}月`;
}

function seasonTick(season: string): string {
  return `${season}赛季`;
}

function matchLabel(row: TeamDashboard['matchRegistrations'][number]): string {
  if (row.seasonMatchNo !== null) {
    return `${row.season}第${row.seasonMatchNo}场`;
  }
  const [, month = '1', day = '1'] = row.startAt.slice(0, 10).split('-');
  return `${Number(month)}月${Number(day)}日`;
}

function categoryAxis(labels: string[]) {
  return {
    type: 'category',
    data: labels,
    axisLabel: { color: CHART_AXIS_TEXT, fontSize: 10 },
    axisLine: { lineStyle: { color: CHART_AXIS_LINE } },
    axisTick: { show: false },
  };
}

function valueAxis(extra: Record<string, unknown> = {}) {
  return {
    type: 'value',
    minInterval: 1,
    axisLabel: { color: CHART_AXIS_TEXT, fontSize: 10 },
    splitLine: { lineStyle: { color: CHART_SPLIT_LINE } },
    ...extra,
  };
}

export interface DashboardChartOptions {
  positions: Record<string, unknown>;
  goals: Record<string, unknown>;
  monthlyGoals: Record<string, unknown>;
  registrations: Record<string, unknown>;
  regions: Record<string, unknown>;
  ledger: Record<string, unknown>;
}

function goalsAssistsBarOption(
  labels: string[],
  rows: ReadonlyArray<{ goals: number; assists: number }>,
): Record<string, unknown> {
  return {
    animationDuration: 300,
    grid: { left: 4, right: 8, top: 16, bottom: 34, containLabel: true },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: LEGEND,
    xAxis: categoryAxis(labels),
    yAxis: valueAxis(),
    series: [
      {
        name: '进球',
        type: 'bar',
        barMaxWidth: 10,
        itemStyle: { color: CHART_COLORS[0], borderRadius: [4, 4, 0, 0] },
        data: rows.map((row) => row.goals),
      },
      {
        name: '助攻',
        type: 'bar',
        barMaxWidth: 10,
        itemStyle: { color: CHART_COLORS[1], borderRadius: [4, 4, 0, 0] },
        data: rows.map((row) => row.assists),
      },
    ],
  };
}

export function buildDashboardOptions(view: TeamDashboard): DashboardChartOptions {
  const months = view.ledgerMonthly.map((row) => row.month);
  return {
    positions: {
      tooltip: { trigger: 'item', formatter: '{b}：{c} 人（{d}%）' },
      legend: LEGEND,
      series: [
        {
          type: 'pie',
          radius: ['45%', '68%'],
          center: ['50%', '44%'],
          avoidLabelOverlap: true,
          itemStyle: { borderColor: CHART_SURFACE, borderWidth: 2 },
          label: { color: '#0f172a', fontSize: 11, formatter: '{b}\n{c} 人' },
          labelLine: { length: 8, length2: 6 },
          data: view.positions.map((row, index) => ({
            name: positionText(row.position),
            value: row.count,
            itemStyle: { color: CHART_COLORS[index] },
          })),
        },
      ],
    },
    goals: goalsAssistsBarOption(
      view.seasonGoalsAssists.map((row) => seasonTick(row.season)),
      view.seasonGoalsAssists,
    ),
    monthlyGoals: goalsAssistsBarOption(
      view.monthlyGoalsAssists.map((row) => monthTick(row.month)),
      view.monthlyGoalsAssists,
    ),
    registrations: {
      animationDuration: 300,
      grid: { left: 4, right: 8, top: 16, bottom: 56, containLabel: true },
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      legend: LEGEND,
      xAxis: {
        type: 'category',
        data: view.matchRegistrations.map(matchLabel),
        axisLabel: {
          color: CHART_AXIS_TEXT,
          fontSize: 10,
          rotate: view.matchRegistrations.length > 8 ? 38 : 0,
        },
        axisLine: { lineStyle: { color: CHART_AXIS_LINE } },
        axisTick: { show: false },
      },
      yAxis: valueAxis(),
      series: [
        {
          name: '正式',
          type: 'bar',
          stack: 'total',
          barMaxWidth: 14,
          itemStyle: { color: CHART_COLORS[0], borderColor: CHART_SURFACE, borderWidth: 2 },
          data: view.matchRegistrations.map((row) => row.formalCount),
        },
        {
          name: '外挂',
          type: 'bar',
          stack: 'total',
          barMaxWidth: 14,
          itemStyle: {
            color: CHART_COLORS[1],
            borderColor: CHART_SURFACE,
            borderWidth: 2,
            borderRadius: [4, 4, 0, 0],
          },
          data: view.matchRegistrations.map((row) => row.guestCount),
        },
      ],
    },
    regions: {
      animationDuration: 300,
      grid: { left: 4, right: 16, top: 8, bottom: 8, containLabel: true },
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      xAxis: valueAxis(),
      yAxis: {
        type: 'category',
        data: view.regions.map((row) => row.regionLabel).reverse(),
        axisLabel: { color: CHART_AXIS_TEXT, fontSize: 10 },
        axisLine: { lineStyle: { color: CHART_AXIS_LINE } },
        axisTick: { show: false },
      },
      series: [
        {
          name: '球员',
          type: 'bar',
          barMaxWidth: 12,
          itemStyle: { color: CHART_COLORS[0], borderRadius: [0, 4, 4, 0] },
          data: view.regions.map((row) => row.count).reverse(),
        },
      ],
    },
    ledger: {
      animationDuration: 300,
      grid: { left: 4, right: 8, top: 16, bottom: 34, containLabel: true },
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      legend: LEGEND,
      xAxis: categoryAxis(months.map(monthTick)),
      yAxis: valueAxis({
        minInterval: undefined,
        axisLabel: {
          color: CHART_AXIS_TEXT,
          fontSize: 10,
          formatter: (value: number) => ledgerAmountText(value),
        },
      }),
      series: [
        {
          name: '收入',
          type: 'bar',
          barMaxWidth: 10,
          itemStyle: { color: CHART_COLORS[0], borderRadius: [4, 4, 0, 0] },
          data: view.ledgerMonthly.map((row) => row.income),
        },
        {
          name: '支出',
          type: 'bar',
          barMaxWidth: 10,
          itemStyle: { color: CHART_COLORS[1], borderRadius: [4, 4, 0, 0] },
          data: view.ledgerMonthly.map((row) => row.expense),
        },
      ],
    },
  };
}
