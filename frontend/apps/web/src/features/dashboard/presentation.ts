/** C19 球队看板的视图派生（02 §5.20、05 §3.22 DBD-01）。 */
import type {
  DashboardChartVisibility,
  DashboardMemberCounts,
  TeamDashboard,
} from '@yunhefc/shared';
import { formatAmount, hasVisibleDashboardChart } from '@yunhefc/shared';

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
  totalIncome: number;
  totalExpense: number;
}

export function buildDashboardBoard(view: TeamDashboard): DashboardBoardView {
  const { window } = view;
  const season = sumGoalsAssists(view.seasonGoalsAssists);
  const monthly = sumGoalsAssists(view.monthlyGoalsAssists);
  return {
    windowText: `${window.fromMonth} 至 ${window.toMonth}`,
    charts: view.charts,
    anyChart: hasVisibleDashboardChart(view.charts),
    showMembers: view.charts.members !== false,
    members: view.members,
    playerCount: view.positions.reduce((sum, row) => sum + row.count, 0),
    regionCount: view.regions.length,
    matchCount: view.matchRegistrations.length,
    totalGoals: season.goals,
    totalAssists: season.assists,
    monthlyGoals: monthly.goals,
    monthlyAssists: monthly.assists,
    totalIncome: view.ledgerMonthly.reduce((sum, row) => sum + row.income, 0),
    totalExpense: view.ledgerMonthly.reduce((sum, row) => sum + row.expense, 0),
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

export function dashboardMoneyText(value: number): string {
  return `¥${formatAmount(value)}`;
}
