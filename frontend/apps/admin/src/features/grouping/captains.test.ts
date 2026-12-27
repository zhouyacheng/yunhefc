import { describe, expect, it } from 'vitest';

import {
  buildGroupingAdjustRequest,
  captainsDirty,
  captainsFromTeams,
  clearMovedCaptain,
  toggleTeamCaptain,
} from './captains';

function player(playerId: number, captain = false) {
  return {
    playerId,
    name: `球员${playerId}`,
    jersey: playerId,
    position: 0,
    manualScore: 3,
    autoScore: null,
    finalScore: 3,
    captain,
  };
}

describe('grouping captains', () => {
  it('reads captains from each team and defaults to null', () => {
    expect(
      captainsFromTeams({ A: [player(1), player(2, true)], B: [player(3)] }),
    ).toEqual({ A: 2, B: null });
    expect(captainsFromTeams({ A: [], B: [] })).toEqual({ A: null, B: null });
  });

  it('toggles a captain on and off without touching the other team', () => {
    const picked = toggleTeamCaptain({ A: null, B: null }, 'A', 2);
    expect(picked).toEqual({ A: 2, B: null });
    expect(toggleTeamCaptain(picked, 'A', 2)).toEqual({ A: null, B: null });
    expect(toggleTeamCaptain(picked, 'B', 3)).toEqual({ A: 2, B: 3 });
  });

  it('clears only the captain from the team the player leaves', () => {
    const captains = { A: 2, B: 3 };
    expect(clearMovedCaptain(captains, 'A', 2)).toEqual({ A: null, B: 3 });
    expect(clearMovedCaptain(captains, 'A', 1)).toBe(captains);
    expect(clearMovedCaptain(captains, 'B', 3)).toEqual({ A: 2, B: null });
  });

  it('marks the draft dirty when only the captain changes', () => {
    const savedTeams = { A: [player(1, true)], B: [player(2)] };
    expect(captainsDirty(savedTeams, { A: 1, B: null })).toBe(false);
    expect(captainsDirty(savedTeams, { A: null, B: null })).toBe(true);
    expect(captainsDirty(savedTeams, { A: 1, B: 2 })).toBe(true);
  });

  it('builds the GRP-04 adjust payload with the captain draft', () => {
    const teams = { A: [player(1), player(2)], B: [player(3)] };
    expect(buildGroupingAdjustRequest('fp-1', teams, { A: 2, B: 3 }, true)).toEqual({
      teams: { A: [1, 2], B: [3] },
      captains: { A: 2, B: 3 },
      expectedFingerprint: 'fp-1',
      confirm: true,
    });
  });
});
