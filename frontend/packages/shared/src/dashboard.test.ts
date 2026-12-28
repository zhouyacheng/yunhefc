import { describe, expect, it } from 'vitest';

import {
  DASHBOARD_CHART_KEYS,
  DASHBOARD_CHART_LABELS,
  hasVisibleDashboardChart,
  type DashboardChartVisibility,
} from './dashboard';

function visibility(overrides: Partial<DashboardChartVisibility> = {}): DashboardChartVisibility {
  return {
    members: true,
    positions: true,
    goals: true,
    monthlyGoals: true,
    registrations: true,
    regions: true,
    ledger: true,
    ...overrides,
  };
}

describe('dashboard chart visibility', () => {
  it('puts members first with its label and keeps all seven keys', () => {
    expect(DASHBOARD_CHART_KEYS).toEqual([
      'members',
      'positions',
      'goals',
      'monthlyGoals',
      'registrations',
      'regions',
      'ledger',
    ]);
    expect(DASHBOARD_CHART_LABELS.members).toBe('人员统计');
  });

  it('excludes members from the chart empty-state check', () => {
    expect(
      hasVisibleDashboardChart(
        visibility({
          positions: false,
          goals: false,
          monthlyGoals: false,
          registrations: false,
          regions: false,
          ledger: false,
        }),
      ),
    ).toBe(false);
    expect(hasVisibleDashboardChart(visibility({ members: false }))).toBe(true);
    expect(hasVisibleDashboardChart(visibility({ members: false, goals: false }))).toBe(true);
  });
});
