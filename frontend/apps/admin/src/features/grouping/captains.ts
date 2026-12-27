import type {
  GroupingAdjustRequest,
  GroupingCaptains,
  GroupingTeam,
  GroupingTeams,
} from '@yunhefc/shared';

export type { GroupingCaptains };

/** 从分组球员快照读取两队队长；无队长返回 null。 */
export function captainsFromTeams(teams: GroupingTeams): GroupingCaptains {
  return {
    A: teams.A.find((player) => player.captain)?.playerId ?? null,
    B: teams.B.find((player) => player.captain)?.playerId ?? null,
  };
}

/** 点击切换该队队长：再次点击当前队长取消队长标记。 */
export function toggleTeamCaptain(
  captains: GroupingCaptains,
  team: GroupingTeam,
  playerId: number,
): GroupingCaptains {
  return { ...captains, [team]: captains[team] === playerId ? null : playerId };
}

/** 球员移出原队时清除其队长标记；目标队既有队长不受影响。 */
export function clearMovedCaptain(
  captains: GroupingCaptains,
  source: GroupingTeam,
  playerId: number,
): GroupingCaptains {
  return captains[source] === playerId ? { ...captains, [source]: null } : captains;
}

/** 草稿队长相对已落库分组是否有变化；仅改队长也进入草稿。 */
export function captainsDirty(
  savedTeams: GroupingTeams,
  draftCaptains: GroupingCaptains,
): boolean {
  const saved = captainsFromTeams(savedTeams);
  return saved.A !== draftCaptains.A || saved.B !== draftCaptains.B;
}

/** 保存分组前构造 GRP-04 调整请求（含草稿队长）。 */
export function buildGroupingAdjustRequest(
  fingerprint: string,
  teams: GroupingTeams,
  captains: GroupingCaptains,
  confirm: boolean,
): GroupingAdjustRequest {
  return {
    teams: {
      A: teams.A.map((player) => player.playerId),
      B: teams.B.map((player) => player.playerId),
    },
    captains: { A: captains.A, B: captains.B },
    expectedFingerprint: fingerprint,
    confirm,
  };
}
