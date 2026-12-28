/** M21 球队看板（05 §3.22 DBD-01、02 §5.20）。 */

export interface TeamDashboardWindow {
  /** YYYY-MM（Asia/Shanghai，含当前月）。 */
  fromMonth: string;
  toMonth: string;
}

export interface DashboardPositionCount {
  position: number;
  /** 枚举名（GOALKEEPER…）；前端按 code 展示中文。 */
  positionLabel: string;
  count: number;
}

/** 当前在册人数：正式队员与外挂分列（均仅计未删除且账号 ACTIVE 的档案）。 */
export interface DashboardMemberCounts {
  formalCount: number;
  guestCount: number;
}

export interface DashboardRegionCount {
  region: string | null;
  regionLabel: string;
  count: number;
}

export interface DashboardSeasonGoalsAssists {
  /** 四位赛季（自然年）。 */
  season: string;
  goals: number;
  assists: number;
}

/** 近 12 个自然月的进球/助攻（P-223）。 */
export interface DashboardMonthlyGoalsAssists {
  /** YYYY-MM。 */
  month: string;
  goals: number;
  assists: number;
}

export interface DashboardMatchRegistration {
  matchId: number;
  title: string;
  startAt: string;
  season: string;
  seasonMatchNo: number | null;
  formalCount: number;
  guestCount: number;
}

export interface DashboardMonthlyLedger {
  /** YYYY-MM。 */
  month: string;
  income: number;
  expense: number;
}

/** 管理后台配置的看板显隐（人员统计 + 6 张图表，P-211/P-223/P-260）。 */
export interface DashboardChartVisibility {
  members: boolean;
  positions: boolean;
  goals: boolean;
  monthlyGoals: boolean;
  registrations: boolean;
  regions: boolean;
  ledger: boolean;
}

/** 看板项键与展示名（人员统计在首位）；B09 表单与 C19 标题共用。 */
export const DASHBOARD_CHART_KEYS = [
  'members',
  'positions',
  'goals',
  'monthlyGoals',
  'registrations',
  'regions',
  'ledger',
] as const;

export type DashboardChartKey = (typeof DASHBOARD_CHART_KEYS)[number];

export const DASHBOARD_CHART_LABELS: Record<DashboardChartKey, string> = {
  members: '人员统计',
  positions: '位置分布',
  goals: '赛季进球 / 助攻',
  monthlyGoals: '月度进球 / 助攻',
  registrations: '每场报名人数',
  regions: '地区分布',
  ledger: '每月账本收支',
};

/** 决定图表区空态的键（排除人员统计卡）；缺失按展示处理（P-260）。 */
const DASHBOARD_EMPTY_STATE_KEYS = DASHBOARD_CHART_KEYS.filter((key) => key !== 'members');

export function hasVisibleDashboardChart(charts: DashboardChartVisibility): boolean {
  return DASHBOARD_EMPTY_STATE_KEYS.some((key) => charts[key] !== false);
}

export interface TeamDashboard {
  window: TeamDashboardWindow;
  charts: DashboardChartVisibility;
  members: DashboardMemberCounts;
  positions: DashboardPositionCount[];
  regions: DashboardRegionCount[];
  seasonGoalsAssists: DashboardSeasonGoalsAssists[];
  monthlyGoalsAssists: DashboardMonthlyGoalsAssists[];
  matchRegistrations: DashboardMatchRegistration[];
  ledgerMonthly: DashboardMonthlyLedger[];
}

/** 月份轴标签：`2026-01` → `1月`。 */
export function dashboardMonthTick(month: string): string {
  return `${Number(month.split('-')[1])}月`;
}

/** 赛季轴标签：`2026` → `2026赛季`。 */
export function dashboardSeasonTick(season: string): string {
  return `${season}赛季`;
}

/** 比赛轴标签：优先赛季场次，缺失时回退 `M月D日`。 */
export function dashboardMatchLabel(row: DashboardMatchRegistration): string {
  if (row.seasonMatchNo !== null) {
    return `${row.season}第${row.seasonMatchNo}场`;
  }
  const [, month = '1', day = '1'] = row.startAt.slice(0, 10).split('-');
  return `${Number(month)}月${Number(day)}日`;
}
