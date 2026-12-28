import type { TeamDashboard } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import {
  goalsAssistsOption,
  ledgerOption,
  monthlyGoalsAssistsOption,
  positionPieOption,
  registrationsOption,
  regionBarOption,
} from './chart-options';

const EMPTY: TeamDashboard = {
  window: { fromMonth: '2026-01', toMonth: '2026-12' },
  charts: {
    members: true,
    positions: true,
    goals: true,
    monthlyGoals: true,
    registrations: true,
    regions: true,
    ledger: true,
  },
  members: { formalCount: 0, guestCount: 0 },
  positions: [0, 1, 2, 3].map((position) => ({ position, positionLabel: '', count: 0 })),
  regions: [],
  seasonGoalsAssists: [
    { season: '2025', goals: 0, assists: 0 },
    { season: '2026', goals: 0, assists: 0 },
  ],
  monthlyGoalsAssists: Array.from({ length: 12 }, (_, index) => ({
    month: `2026-${String(index + 1).padStart(2, '0')}`,
    goals: 0,
    assists: 0,
  })),
  matchRegistrations: [],
  ledgerMonthly: Array.from({ length: 12 }, (_, index) => ({
    month: `2026-${String(index + 1).padStart(2, '0')}`,
    income: 0,
    expense: 0,
  })),
};

function series(option: unknown): Array<Record<string, unknown>> {
  return (option as { series: Array<Record<string, unknown>> }).series;
}

describe('dashboard chart options', () => {
  it('renders four position slices with fixed colours', () => {
    const option = positionPieOption({
      ...EMPTY,
      positions: EMPTY.positions.map((row) => ({ ...row, count: 1 })),
    });
    const data = series(option)[0]!.data as Array<{ itemStyle: { color: string } }>;
    expect(data).toHaveLength(4);
    expect(data[0]!.itemStyle.color).toBe('#2a78d6');
    expect(data[3]!.itemStyle.color).toBe('#eda100');
  });

  it('zero-fills seasons for goals and twelve months for ledger', () => {
    expect(series(goalsAssistsOption(EMPTY))).toHaveLength(2);
    expect((series(goalsAssistsOption(EMPTY))[0]!.data as unknown[]).length).toBe(2);
    expect((series(ledgerOption(EMPTY))[0]!.data as unknown[]).length).toBe(12);
  });

  it('renders twelve months of goals and assists', () => {
    const stacks = series(monthlyGoalsAssistsOption(EMPTY));
    expect(stacks.map((row) => row.name)).toEqual(['进球', '助攻']);
    expect((stacks[0]!.data as unknown[]).length).toBe(12);
  });

  it('renders registrations as a formal/guest stack', () => {
    const option = registrationsOption({
      ...EMPTY,
      matchRegistrations: [
        {
          matchId: 1,
          title: '比赛',
          startAt: '2026-12-01T16:00:00+08:00',
          season: '2026',
          seasonMatchNo: 6,
          formalCount: 8,
          guestCount: 2,
        },
      ],
    });
    const stacks = series(option);
    expect(stacks.map((row) => row.name)).toEqual(['正式', '外挂']);
    expect(stacks[0]!.stack).toBe('total');
    expect(stacks[0]!.data).toEqual([8]);
    expect(stacks[1]!.data).toEqual([2]);
  });

  it('sorts region bars descending by inverting the category order', () => {
    const option = regionBarOption({
      ...EMPTY,
      regions: [
        { region: '上海', regionLabel: '上海', count: 8 },
        { region: '苏州', regionLabel: '苏州', count: 2 },
      ],
    });
    const yAxis = option.yAxis as { data: string[] };
    expect(yAxis.data).toEqual(['苏州', '上海']);
  });
});
