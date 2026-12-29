import { describe, expect, it } from 'vitest';

import type { LineupView, MatchEvent, MatchSummary } from '../miniprogram/types/api';
import { buildLineupBoard } from '../miniprogram/utils/lineup-view';

function match(overrides: Partial<MatchSummary> = {}): MatchSummary {
  return {
    id: 1,
    title: '比赛',
    type: 0,
    typeLabel: 'OFFICIAL',
    startAt: '2026-12-06T20:00:00+08:00',
    endAt: '2026-12-06T22:00:00+08:00',
    venue: '球场',
    season: '2026',
    homeTeamName: '云河FC',
    awayTeamName: '对手FC',
    ourSide: 0,
    scoreHome: 0,
    scoreAway: 0,
    status: 2,
    statusLabel: 'LOCKED',
    totalMatchNo: 1,
    seasonMatchNo: 1,
    capacity: 20,
    guestCapacity: 4,
    waitlistCapacity: 3,
    confirmedCount: 10,
    guestCount: 0,
    waitlistCount: 0,
    ...overrides,
  };
}

const lineup: LineupView = {
  side: 0,
  formation: {
    id: 1,
    name: '3-3-1',
    isPreset: true,
    slots: [
      { slotKey: 'GK', role: 0, roleLabel: 'GOALKEEPER', x: 50, y: 90 },
      { slotKey: 'LB', role: 1, roleLabel: 'DEFENDER', x: 20, y: 70 },
    ],
  },
  starters: [
    { slotKey: 'GK', player: { id: 1, name: '门神', jersey: 1, position: 0 } },
    { slotKey: 'LB', player: null },
  ],
  bench: [{ id: 9, name: '替补甲', jersey: 9, position: 3 }],
};

function event(overrides: Partial<MatchEvent> = {}): MatchEvent {
  return {
    id: 1,
    type: 0,
    team: 0,
    player: { id: 1, name: '门神', jersey: 1, position: 0 },
    assistPlayer: null,
    inPlayer: null,
    outPlayer: null,
    minute: 10,
    half: 0,
    penalty: false,
    updatedAt: '2026-01-01T00:00:00+08:00',
    version: 0,
    ...overrides,
  };
}

describe('buildLineupBoard', () => {
  it('maps formation slots to filled and empty rows', () => {
    const board = buildLineupBoard(lineup, match());

    expect(board.formationName).toBe('3-3-1');
    expect(board.slots[0]).toMatchObject({
      slotKey: 'GK',
      filled: true,
      jerseyText: '#1',
      name: '门神',
      playerId: 1,
      clickable: true,
    });
    expect(board.slots[1]).toMatchObject({
      slotKey: 'LB',
      filled: false,
      roleText: '后卫',
      name: '空位',
      playerId: null,
      clickable: false,
    });
    expect(board.bench[0]).toMatchObject({ id: 9, label: '替补甲 #9', clickable: true });
    expect(board.opponent).toBe(false);
  });

  it('marks opponent sides for external matches only', () => {
    expect(buildLineupBoard({ ...lineup, side: 1 }, match()).opponent).toBe(true);
    expect(buildLineupBoard({ ...lineup, side: 1 }, match({ type: 1 })).opponent).toBe(false);
  });

  it('marks guest starters and bench players as non-clickable', () => {
    const board = buildLineupBoard(
      {
        ...lineup,
        starters: [
          { slotKey: 'GK', player: { id: 1, name: '门神', jersey: 1, position: 0 } },
          { slotKey: 'LB', player: { id: 5, name: '外挂甲', jersey: 30, position: 1 } },
        ],
        bench: [
          { id: 9, name: '替补甲', jersey: 9, position: 3 },
          { id: 10, name: '外挂乙', jersey: 31, position: 3 },
        ],
      },
      match(),
      new Set([5, 10]),
    );

    expect(board.slots.map((slot) => slot.clickable)).toEqual([true, false]);
    expect(board.bench.map((row) => row.clickable)).toEqual([true, false]);
  });

  it('guest list unresolved marks every player as non-clickable', () => {
    const board = buildLineupBoard(lineup, match(), null);

    expect(board.slots[0].clickable).toBe(false);
    expect(board.bench[0].clickable).toBe(false);
  });

  it('attaches distinct markers for goal, penalty, own goal and assist on the viewed side', () => {
    const board = buildLineupBoard(lineup, match(), new Set(), [
      event({
        id: 1,
        player: { id: 1, name: '门神', jersey: 1, position: 0 },
        assistPlayer: { id: 9, name: '替补甲', jersey: 9, position: 3 },
      }),
      event({
        id: 2,
        player: { id: 1, name: '门神', jersey: 1, position: 0 },
        penalty: true,
      }),
      event({
        id: 3,
        team: 1,
        player: { id: 1, name: '门神', jersey: 1, position: 0 },
      }),
      event({
        id: 4,
        type: 1,
        player: { id: 9, name: '替补甲', jersey: 9, position: 3 },
      }),
      event({
        id: 5,
        type: 2,
        inPlayer: { id: 9, name: '替补甲', jersey: 9, position: 3 },
      }),
    ]);

    expect(board.slots[0].markers.map((marker) => [marker.kind, marker.icon, marker.text])).toEqual([
      ['goal', '⚽', ''],
      ['penalty', '⚽', '点'],
    ]);
    expect(board.slots[0].markerLabel).toBe('进球 1 次，点球 1 次');
    expect(board.slots[0].ariaLabel).toBe('门神 的比赛数据，进球 1 次，点球 1 次');
    expect(board.bench[0].markers.map((marker) => [marker.kind, marker.icon, marker.text])).toEqual([
      ['own-goal', '⚽', '乌'],
      ['assist', '👟', ''],
    ]);
    expect(board.bench[0].markerLabel).toBe('乌龙球 1 次，助攻 1 次');
    expect(board.bench[0].ariaLabel).toBe('替补甲 #9 的比赛数据，乌龙球 1 次，助攻 1 次');
    expect(board.slots[1]).toMatchObject({ markers: [], markerLabel: '', ariaLabel: '' });
  });

  it('keeps markers empty when there are no events', () => {
    const board = buildLineupBoard(lineup, match());

    expect(board.slots[0].markers).toEqual([]);
    expect(board.slots[0].ariaLabel).toBe('门神 的比赛数据');
    expect(board.bench[0].markers).toEqual([]);
  });
});
