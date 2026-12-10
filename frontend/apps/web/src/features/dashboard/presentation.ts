/** C19 球队看板的视图派生（02 §5.20、05 §3.22 DBD-01）。 */
import type { DashboardChartVisibility, TeamDashboard } from '@yunhefc/shared';
import { formatAmount, hasVisibleDashboardChart } from '@yunhefc/shared';

export interface DashboardBoardView {
  windowText: string;
  charts: DashboardChartVisibility;
  anyChart: boolean;
  playerCount: number;
  regionCount: number;
  matchCount: number;
  totalGoals: number;
  totalAssists: number;
  totalIncome: number;
  totalExpense: number;
}

export function buildDashboardBoard(view: TeamDashboard): DashboardBoardView {
  const { window } = view;
  return {
    windowText: `${window.fromMonth} 至 ${window.toMonth}`,
    charts: view.charts,
    anyChart: hasVisibleDashboardChart(view.charts),
    playerCount: view.positions.reduce((sum, row) => sum + row.count, 0),
    regionCount: view.regions.length,
    matchCount: view.matchRegistrations.length,
    totalGoals: view.monthlyGoalsAssists.reduce((sum, row) => sum + row.goals, 0),
    totalAssists: view.monthlyGoalsAssists.reduce((sum, row) => sum + row.assists, 0),
    totalIncome: view.ledgerMonthly.reduce((sum, row) => sum + row.income, 0),
    totalExpense: view.ledgerMonthly.reduce((sum, row) => sum + row.expense, 0),
  };
}

export function dashboardMoneyText(value: number): string {
  return `¥${formatAmount(value)}`;
}
