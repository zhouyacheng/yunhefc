import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

import { describe, expect, it } from 'vitest';

import type { AuthUser, TeamDashboard } from '../miniprogram/types/api';
import {
  buildDashboardBoard,
  buildDashboardOptions,
  dashboardAccessState,
  dashboardVisible,
} from '../miniprogram/utils/dashboard';

function user(status: number): AuthUser {
  return {
    id: 2,
    name: '张伟',
    phoneMasked: '139****0002',
    status,
    statusLabel: status === 0 ? 'PENDING' : 'ACTIVE',
    roles: ['PLAYER'],
    createdAt: '2026-01-01T00:00:00+08:00',
    wechatBound: true,
  };
}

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
    { season: '2025', goals: 0, assists: 0 },
    { season: '2026', goals: 2, assists: 1 },
  ],
  monthlyGoalsAssists: Array.from({ length: 12 }, (_, index) => ({
    month: `2026-${String(index + 1).padStart(2, '0')}`,
    goals: index === 11 ? 2 : 1,
    assists: index === 11 ? 1 : 0,
  })),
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
  ledgerMonthly: Array.from({ length: 12 }, (_, index) => ({
    month: `2026-${String(index + 1).padStart(2, '0')}`,
    income: index === 11 ? 1200 : 0,
    expense: index === 11 ? 800.5 : 0,
  })),
};

describe('dashboard access', () => {
  it('requires login, active account and dashboard:view:any', () => {
    expect(dashboardAccessState(null, ['dashboard:view:any'])).toBe('guest');
    expect(dashboardAccessState(user(0), ['dashboard:view:any'])).toBe('pending');
    expect(dashboardAccessState(user(1), ['vote:view:any'])).toBe('blocked');
    expect(dashboardAccessState(user(1), ['dashboard:view:any'])).toBe('ok');
    expect(dashboardVisible(user(1), ['dashboard:view:any'])).toBe(true);
  });
});

describe('dashboard view', () => {
  it('summarizes counts and money', () => {
    const board = buildDashboardBoard(VIEW);
    expect(board.members).toEqual({ formalCount: 10, guestCount: 3 });
    expect(board.playerCount).toBe(10);
    expect(board.regionCount).toBe(2);
    expect(board.matchCount).toBe(1);
    expect(board.totalGoals).toBe(2);
    expect(board.totalAssists).toBe(1);
    expect(board.monthlyGoals).toBe(13);
    expect(board.monthlyAssists).toBe(1);
    expect(board.totalFormal).toBe(8);
    expect(board.totalGuest).toBe(2);
    expect(board.incomeText).toBe('¥1,200.00');
    expect(board.expenseText).toBe('¥800.50');
    expect(board.anyChart).toBe(true);
    expect(board.showMembers).toBe(true);
  });

  it('marks the board empty when every chart is hidden', () => {
    const board = buildDashboardBoard({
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
    });
    expect(board.anyChart).toBe(false);
    expect(board.charts.ledger).toBe(false);
    expect(board.charts.members).toBe(true);
    expect(board.showMembers).toBe(true);
  });

  it('excludes members from the chart empty-state check', () => {
    const membersOff = buildDashboardBoard({
      ...VIEW,
      charts: {
        members: false,
        positions: true,
        goals: false,
        monthlyGoals: false,
        registrations: false,
        regions: false,
        ledger: false,
      },
    });
    expect(membersOff.anyChart).toBe(true);
    expect(membersOff.charts.members).toBe(false);
    expect(membersOff.showMembers).toBe(false);
  });

  it('binds the members card visibility to showMembers in the template', () => {
    const wxml = readFileSync(
      fileURLToPath(
        new URL('../miniprogram/packageDashboard/pages/dashboard/index.wxml', import.meta.url),
      ),
      'utf8',
    );
    expect(wxml).toMatch(/<view\b[^>]*\bwx:if="\{\{\s*board\.showMembers\s*\}\}"[^>]*>/);
    expect(wxml).toContain('人员统计');
  });

  it('builds six ECharts options with fixed series and zero fill', () => {
    const options = buildDashboardOptions(VIEW);
    const goals = options.goals.series as Array<{ name: string; data: number[] }>;
    expect(goals.map((row) => row.name)).toEqual(['进球', '助攻']);
    expect(goals[0]!.data).toHaveLength(2);
    expect(goals[0]!.data[1]).toBe(2);

    const monthly = options.monthlyGoals.series as Array<{ name: string; data: number[] }>;
    expect(monthly.map((row) => row.name)).toEqual(['进球', '助攻']);
    expect(monthly[0]!.data).toHaveLength(12);
    expect(monthly[0]!.data[11]).toBe(2);

    const registrations = options.registrations.series as Array<{
      name: string;
      stack?: string;
      data: number[];
    }>;
    expect(registrations.map((row) => row.name)).toEqual(['正式', '外挂']);
    expect(registrations[0]!.stack).toBe('total');
    expect(registrations[1]!.data).toEqual([2]);

    const regions = options.regions.yAxis as { data: string[] };
    expect(regions.data).toEqual(['未填写', '上海']);
  });
});
