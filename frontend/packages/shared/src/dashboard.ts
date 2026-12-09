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

export interface DashboardRegionCount {
  region: string | null;
  regionLabel: string;
  count: number;
}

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

export interface TeamDashboard {
  window: TeamDashboardWindow;
  positions: DashboardPositionCount[];
  regions: DashboardRegionCount[];
  monthlyGoalsAssists: DashboardMonthlyGoalsAssists[];
  matchRegistrations: DashboardMatchRegistration[];
  ledgerMonthly: DashboardMonthlyLedger[];
}

/** 月份轴标签：`2026-01` → `1月`。 */
export function dashboardMonthTick(month: string): string {
  return `${Number(month.split('-')[1])}月`;
}

/** 比赛轴标签：优先赛季场次，缺失时回退 `M月D日`。 */
export function dashboardMatchLabel(row: DashboardMatchRegistration): string {
  if (row.seasonMatchNo !== null) {
    return `${row.season}第${row.seasonMatchNo}场`;
  }
  const [, month = '1', day = '1'] = row.startAt.slice(0, 10).split('-');
  return `${Number(month)}月${Number(day)}日`;
}
