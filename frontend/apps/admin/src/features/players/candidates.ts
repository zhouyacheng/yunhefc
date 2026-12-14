import type { PlayerAdmin } from '@yunhefc/shared';

/** 已报名球员不再进入候选；后端仍会兜底重复报名。 */
export function pickSignupCandidates(
  players: PlayerAdmin[],
  registeredPlayerIds: ReadonlySet<number>,
): PlayerAdmin[] {
  return players.filter((player) => !registeredPlayerIds.has(player.id));
}
