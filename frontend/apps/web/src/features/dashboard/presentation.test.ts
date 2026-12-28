import type { TeamDashboard } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { buildDashboardBoard, dashboardMoneyText } from './presentation';

const VIEW: TeamDashboard = {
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
  members: { formalCount: 10, guestCount: 3 },
  positions: [
    { position: 0, positionLabel: 'GOALKEEPER', count: 1 },
    { position: 1, positionLabel: 'DEFENDER', count: 2 },
    { position: 2, positionLabel: 'MIDFIELDER', count: 3 },
    { position: 3, positionLabel: 'FORWARD', count: 4 },
  ],
  regions: [
    { region: '上海', regionLabel: '上海', count: 8 },
    { region: null, regionLabel: '未填写', count: 2 },
  ],
  seasonGoalsAssists: [
    { season: '2025', goals: 2, assists: 1 },
    { season: '2026', goals: 3, assists: 4 },
  ],
  monthlyGoalsAssists: [
    { month: '2026-01', goals: 1, assists: 0 },
    { month: '2026-02', goals: 2, assists: 2 },
  ],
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
  ledgerMonthly: [
    { month: '2026-01', income: 1200, expense: 800.5 },
    { month: '2026-02', income: 0, expense: 100 },
  ],
};

describe('buildDashboardBoard', () => {
  it('summarizes counts and totals', () => {
    const board = buildDashboardBoard(VIEW);
    expect(board.windowText).toBe('2026-01 至 2026-12');
    expect(board.members).toEqual({ formalCount: 10, guestCount: 3 });
    expect(board.playerCount).toBe(10);
    expect(board.regionCount).toBe(2);
    expect(board.anyChart).toBe(true);
    expect(board.showMembers).toBe(true);
    expect(board.charts.goals).toBe(true);
    expect(board.matchCount).toBe(1);
    expect(board.totalGoals).toBe(5);
    expect(board.totalAssists).toBe(5);
    expect(board.monthlyGoals).toBe(3);
    expect(board.monthlyAssists).toBe(2);
    expect(board.totalIncome).toBe(1200);
    expect(board.totalExpense).toBe(900.5);
  });

  it('formats money with two decimals', () => {
    expect(dashboardMoneyText(1200)).toBe('¥1,200.00');
  });

  it('keeps anyChart based on the six charts, excluding members', () => {
    const onlyMembers: TeamDashboard = {
      ...VIEW,
      charts: {
        members: true,
        positions: false,
        goals: false,
        monthlyGoals: false,
        registrations: false,
        regions: false,
        ledger: false,
      },
    };
    expect(buildDashboardBoard(onlyMembers).anyChart).toBe(false);
    expect(buildDashboardBoard(onlyMembers).charts.members).toBe(true);
    expect(buildDashboardBoard(onlyMembers).showMembers).toBe(true);

    const membersOff: TeamDashboard = {
      ...onlyMembers,
      charts: { ...onlyMembers.charts, members: false, goals: true },
    };
    expect(buildDashboardBoard(membersOff).anyChart).toBe(true);
    expect(buildDashboardBoard(membersOff).showMembers).toBe(false);
  });
});
