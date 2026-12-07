/** B06 策略 2「按固定小组」的选组校验与组对历史提示（02 §6.8、05 GRP-03/FGR-08）。 */
import type { FixedGroupPairing } from '@yunhefc/shared';

export interface FixedGroupSelection {
  A: number[];
  B: number[];
}

/** 与后端 GRP-03 同口径：每侧恰 2 个、共 4 个互不重叠且属于当前已公示周期。 */
export function fixedGroupSelectionError(
  selection: FixedGroupSelection,
  groups: readonly { id: number }[],
): string | null {
  if (groups.length < 4) {
    return '当前周期固定组不足 4 个，无法使用按固定小组策略。';
  }
  if (selection.A.length !== 2 || selection.B.length !== 2) {
    return '每队需选择 2 个固定组（共 4 个）。';
  }
  const all = [...selection.A, ...selection.B];
  if (new Set(all).size !== 4) {
    return '四个固定组不能重复。';
  }
  const known = new Set(groups.map((group) => group.id));
  if (!all.every((id) => known.has(id))) {
    return '固定组不属于当前已公示周期，请刷新后重试。';
  }
  return null;
}

function pairingKey(a: readonly number[], b: readonly number[]): string {
  const sort = (values: readonly number[]) => [...values].sort((x, y) => x - y).join(',');
  return `${sort(a)}|${sort(b)}`;
}

/** 本季度已用组对次数；sideA/sideB 为固定组号，A/B 侧不互换。 */
export function pairingUsageCount(
  pairings: readonly Pick<FixedGroupPairing, 'sideA' | 'sideB'>[],
  sideA: readonly number[],
  sideB: readonly number[],
): number {
  const target = pairingKey(sideA, sideB);
  return pairings.filter((item) => pairingKey(item.sideA, item.sideB) === target).length;
}

/** 组对历史提示：从未搭配过时标注「较少搭配」。 */
export function pairingHint(count: number): string {
  return count === 0 ? '较少搭配' : `已搭配 ${count} 次`;
}
