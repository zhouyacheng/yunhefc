/** B16 纯逻辑（02 §6.18、05 §3.21 FGR-02~08）；页面与单测共用。 */
import type {
  FixedGroupAdjustRequest,
  FixedGroupCycleDetail,
  FixedGroupMember,
  FixedGroupPairing,
  FixedGroupSwapRequest,
} from '@yunhefc/shared';
import { fixedGroupStatusText } from '@yunhefc/shared';

export const FIXED_GROUP_STATUS_OPTIONS: ReadonlyArray<{ value: string; text: string }> = [
  { value: '0', text: fixedGroupStatusText(0) },
  { value: '1', text: fixedGroupStatusText(1) },
];

/** 草稿本地结构：按组号持有成员对象，便于拖拽/点选后立即渲染。 */
export interface FixedGroupDraftGroup {
  groupNo: number;
  players: FixedGroupMember[];
}

export interface FixedGroupDraft {
  groups: FixedGroupDraftGroup[];
  pool: FixedGroupMember[];
}

/** FGR-03 → 本地草稿；组与池按服务端顺序展示。 */
export function draftOf(detail: FixedGroupCycleDetail): FixedGroupDraft {
  return {
    groups: detail.groups.map((group) => ({
      groupNo: group.groupNo,
      players: [...group.members],
    })),
    pool: [...detail.pool],
  };
}

/** 本地草稿与详情成员归属是否一致；用于「保存/放弃」启用与小标题状态。 */
export function draftDirty(draft: FixedGroupDraft, detail: FixedGroupCycleDetail): boolean {
  const original = membershipOfDetail(detail);
  const current = membershipOfDraft(draft);
  if (original.size !== current.size) {
    return true;
  }
  for (const [playerId, groupNo] of original) {
    if (current.get(playerId) !== groupNo) {
      return true;
    }
  }
  return false;
}

function membershipOfDetail(detail: FixedGroupCycleDetail): Map<number, number | null> {
  const map = new Map<number, number | null>();
  for (const group of detail.groups) {
    for (const member of group.members) {
      map.set(member.playerId, group.groupNo);
    }
  }
  for (const member of detail.pool) {
    map.set(member.playerId, null);
  }
  return map;
}

function membershipOfDraft(draft: FixedGroupDraft): Map<number, number | null> {
  const map = new Map<number, number | null>();
  for (const group of draft.groups) {
    for (const player of group.players) {
      map.set(player.playerId, group.groupNo);
    }
  }
  for (const player of draft.pool) {
    map.set(player.playerId, null);
  }
  return map;
}

/** 把球员移到目标组（null = 机动池）；目标组按原组内顺序插入并保持排名升序。 */
export function movedDraft(
  draft: FixedGroupDraft,
  playerId: number,
  targetGroupNo: number | null,
): FixedGroupDraft {
  let moving: FixedGroupMember | null = null;
  const groups = draft.groups.map((group) => ({
    groupNo: group.groupNo,
    players: group.players.filter((player) => {
      if (player.playerId !== playerId) {
        return true;
      }
      moving = player;
      return false;
    }),
  }));
  let pool = draft.pool.filter((player) => {
    if (player.playerId !== playerId) {
      return true;
    }
    moving = player;
    return false;
  });
  if (!moving) {
    return draft;
  }
  const player: FixedGroupMember = moving;
  if (targetGroupNo === null) {
    pool = [...pool, player].sort((a, b) => a.rankNo - b.rankNo || a.playerId - b.playerId);
  } else {
    const target = groups.find((group) => group.groupNo === targetGroupNo);
    if (!target) {
      return draft;
    }
    target.players = [...target.players, player].sort(
      (a, b) => a.rankNo - b.rankNo || a.playerId - b.playerId,
    );
  }
  return { groups, pool };
}

/** FGR-05 客户端前置校验：组号 1–N 连续、成员无重复且恰好覆盖周期名单。 */
export function adjustmentError(
  draft: FixedGroupDraft,
  detail: FixedGroupCycleDetail,
): string | null {
  const groupCount = detail.groups.length;
  if (draft.groups.length !== groupCount) {
    return `组数应为 ${groupCount} 组`;
  }
  const groupNos = draft.groups.map((group) => group.groupNo).sort((a, b) => a - b);
  const contiguous = groupNos.every((groupNo, index) => groupNo === index + 1);
  if (!contiguous) {
    return `组号必须为 1–${groupCount} 连续`;
  }
  const memberIds = new Set<number>([
    ...detail.groups.flatMap((group) => group.members.map((member) => member.playerId)),
    ...detail.pool.map((member) => member.playerId),
  ]);
  const seen = new Set<number>();
  for (const playerId of draftPlayerIds(draft)) {
    if (!memberIds.has(playerId)) {
      return '调整方案包含未知球员';
    }
    if (seen.has(playerId)) {
      return '调整方案存在重复球员';
    }
    seen.add(playerId);
  }
  if (seen.size !== memberIds.size) {
    return '调整方案必须覆盖全部固定小组成员与机动池';
  }
  return null;
}

export function draftPlayerIds(draft: FixedGroupDraft): number[] {
  return [
    ...draft.groups.flatMap((group) => group.players.map((player) => player.playerId)),
    ...draft.pool.map((player) => player.playerId),
  ];
}

/** FGR-05 请求体；调用前须已通过 adjustmentError。 */
export function buildAdjustRequest(
  draft: FixedGroupDraft,
  detail: FixedGroupCycleDetail,
): FixedGroupAdjustRequest {
  return {
    groups: draft.groups
      .slice()
      .sort((a, b) => a.groupNo - b.groupNo)
      .map((group) => ({
        groupNo: group.groupNo,
        playerIds: group.players.map((player) => player.playerId),
      })),
    pool: draft.pool.map((player) => player.playerId),
    expectedFingerprint: detail.rosterFingerprint,
  };
}

/** FGR-07 客户端前置校验：仅已公示，且双方属于不同固定组的成员。 */
export function swapError(
  detail: FixedGroupCycleDetail,
  request: FixedGroupSwapRequest,
): string | null {
  if (detail.status !== 1) {
    return '仅已公示周期允许等额互换';
  }
  const outGroup = detail.groups.find((group) => group.groupNo === request.outGroupNo);
  const inGroup = detail.groups.find((group) => group.groupNo === request.inGroupNo);
  if (!outGroup || !inGroup) {
    return '请选择有效的固定组';
  }
  if (outGroup.groupNo === inGroup.groupNo) {
    return '互换双方必须来自不同固定组';
  }
  if (!outGroup.members.some((member) => member.playerId === request.outPlayerId)) {
    return '换出球员不属于所选固定组';
  }
  if (!inGroup.members.some((member) => member.playerId === request.inPlayerId)) {
    return '换入球员不属于所选固定组';
  }
  return null;
}

/** 周期列表筛选 token：状态仅接受 0/1，清空回写的 undefined 归一为不筛选。 */
export function cycleFilterKey(status: string | null | undefined, quarter: string): string {
  const normalized = status === '0' || status === '1' ? status : '';
  return `${normalized}|${quarter.trim()}`;
}

/** 周期列表季度筛选：空表示不筛选，非空须为 YYYYQn。 */
export function quarterFilterError(input: string): string | null {
  const value = input.trim();
  if (!value) {
    return null;
  }
  return /^\d{4}Q[1-4]$/.test(value) ? null : '季度格式应为 YYYYQn（如 2026Q4）';
}

export interface FixedGroupPairingCount {
  groupA: number;
  groupB: number;
  count: number;
}

/** FGR-08 组对次数：两侧固定组的笛卡尔积按无序组对累计。 */
export function pairingCounts(pairings: readonly FixedGroupPairing[]): FixedGroupPairingCount[] {
  const counts = new Map<string, FixedGroupPairingCount>();
  for (const pairing of pairings) {
    for (const a of pairing.sideA) {
      for (const b of pairing.sideB) {
        if (a === b) {
          continue;
        }
        const [groupA, groupB] = a < b ? [a, b] : [b, a];
        const key = `${groupA}-${groupB}`;
        const entry = counts.get(key) ?? { groupA, groupB, count: 0 };
        entry.count += 1;
        counts.set(key, entry);
      }
    }
  }
  return [...counts.values()].sort(
    (left, right) =>
      right.count - left.count || left.groupA - right.groupA || left.groupB - right.groupB,
  );
}
