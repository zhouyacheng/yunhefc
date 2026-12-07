/** B06 策略 2「按固定小组」的选组校验与组对历史提示（02 §6.8、05 GRP-03/FGR-08）。 */
import type {
  FixedGroupCycleDetail,
  FixedGroupCycleSummary,
  FixedGroupPairing,
  FixedGroupPairings,
  Page,
} from '@yunhefc/shared';
import { fixedGroupQuarterOf } from '@yunhefc/shared';

export interface FixedGroupSelection {
  A: number[];
  B: number[];
}

/** 每侧最多可选固定组数，与后端 GRP-03 / `@Size(max=4)` 同口径（P-193）。 */
export const MAX_FIXED_GROUPS_PER_SIDE = 4;

/** 与后端 GRP-03 同口径：每侧 1–4 个、两侧互不重叠且属于当前已公示周期（P-193）。 */
export function fixedGroupSelectionError(
  selection: FixedGroupSelection,
  groups: readonly { id: number }[],
): string | null {
  if (groups.length < 2) {
    return '当前周期固定组不足 2 个，无法使用按固定小组策略。';
  }
  const withinLimit = (ids: readonly number[]) =>
    ids.length >= 1 && ids.length <= MAX_FIXED_GROUPS_PER_SIDE;
  if (!withinLimit(selection.A) || !withinLimit(selection.B)) {
    return `每队需选择 1–${MAX_FIXED_GROUPS_PER_SIDE} 个固定组。`;
  }
  const all = [...selection.A, ...selection.B];
  if (new Set(all).size !== all.length) {
    return '固定组不能重复选择。';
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

export interface FixedGroupLoadDecision {
  quarter: string | null;
  error: string;
}

/**
 * B06 策略 2 按比赛开赛日所在季度加载（P-195）；开赛时间缺失时不回退到最新已公示周期。
 */
export function decideFixedGroupLoad(
  hasMatch: boolean,
  startAt: string | null | undefined,
): FixedGroupLoadDecision {
  if (!hasMatch) {
    return { quarter: null, error: '' };
  }
  const quarter = fixedGroupQuarterOf(startAt);
  return quarter
    ? { quarter, error: '' }
    : { quarter: null, error: '比赛开赛时间缺失，无法加载固定小组。' };
}

export interface FixedGroupCycleLoader {
  listCycles: (query: {
    status: number;
    quarter: string;
    page: number;
    pageSize: number;
  }) => Promise<Page<FixedGroupCycleSummary>>;
  getCycle: (id: number) => Promise<FixedGroupCycleDetail>;
  listPairings: (id: number) => Promise<FixedGroupPairings>;
}

export interface FixedGroupCycleLoad {
  cycle: FixedGroupCycleDetail | null;
  pairings: FixedGroupPairing[];
}

/** FGR-02 按季度取最新已公示周期，再取详情（FGR-03）与组对历史（FGR-08）。 */
export async function loadPublishedFixedGroups(
  quarter: string,
  loader: FixedGroupCycleLoader,
): Promise<FixedGroupCycleLoad> {
  const page = await loader.listCycles({ status: 1, quarter, page: 1, pageSize: 10 });
  const latest = page.items[0];
  if (!latest) {
    return { cycle: null, pairings: [] };
  }
  const [cycle, pairings] = await Promise.all([
    loader.getCycle(latest.id),
    loader.listPairings(latest.id),
  ]);
  return { cycle, pairings: pairings.items };
}
