import { describe, expect, it } from 'vitest';

import { LINEUP_ASSIST_ICON, LINEUP_GOAL_ICON, lineupEventMarkers, type MatchEvent } from './index';

function event(overrides: Partial<MatchEvent>): MatchEvent {
  return {
    id: 1,
    type: 0,
    team: 0,
    player: { id: 1, name: '球员1', position: 3 },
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

describe('lineupEventMarkers', () => {
  it('separates normal goals, penalties and own goals and counts assists from GOAL events', () => {
    const markers = lineupEventMarkers(
      [
        event({
          id: 1,
          player: { id: 1, name: '甲', position: 3 },
          assistPlayer: { id: 2, name: '乙', position: 2 },
        }),
        event({
          id: 2,
          player: { id: 1, name: '甲', position: 3 },
          penalty: true,
        }),
        event({
          id: 3,
          type: 1,
          player: { id: 1, name: '甲', position: 3 },
        }),
        event({ id: 4, team: 1, player: { id: 1, name: '甲', position: 3 } }),
        event({ id: 5, type: 2, inPlayer: { id: 1, name: '甲', position: 3 } }),
        event({ id: 6, type: 3, player: { id: 2, name: '乙', position: 2 } }),
      ],
      0,
    );

    expect(markers.get(1)).toMatchObject({
      goals: 1,
      penalties: 1,
      ownGoals: 1,
      assists: 0,
      label: '进球 1 次，点球 1 次，乌龙球 1 次',
    });
    expect(markers.get(1)?.icons.map((icon) => [icon.kind, icon.icon, icon.text])).toEqual([
      ['goal', LINEUP_GOAL_ICON, ''],
      ['penalty', LINEUP_GOAL_ICON, '点'],
      ['own-goal', LINEUP_GOAL_ICON, '乌'],
    ]);
    expect(markers.get(2)).toMatchObject({ goals: 0, assists: 1, label: '助攻 1 次' });
    expect(markers.get(2)?.icons.map((icon) => icon.icon)).toEqual([LINEUP_ASSIST_ICON]);
  });

  it('orders scoring markers before assists and supports multiple types on the same player', () => {
    const markers = lineupEventMarkers(
      [
        event({
          player: { id: 1, name: '甲', position: 3 },
          assistPlayer: { id: 1, name: '甲', position: 3 },
        }),
        event({
          id: 2,
          penalty: true,
          player: { id: 1, name: '甲', position: 3 },
        }),
      ],
      0,
    );

    expect(markers.get(1)).toMatchObject({
      goals: 1,
      penalties: 1,
      ownGoals: 0,
      assists: 1,
      label: '进球 1 次，点球 1 次，助攻 1 次',
    });
    expect(markers.get(1)?.icons.map((icon) => icon.kind)).toEqual([
      'goal',
      'penalty',
      'assist',
    ]);
  });

  it('returns an empty map without events', () => {
    expect(lineupEventMarkers([], 0).size).toBe(0);
    expect(lineupEventMarkers(null, 1).size).toBe(0);
  });
});
