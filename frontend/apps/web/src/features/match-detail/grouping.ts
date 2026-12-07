/** C03 分组策略 2 的侧别固定组与补位来源展示（GRP-01，P-191）。 */
import type { FixedGroupFill, GroupingFixedGroups } from '@yunhefc/shared';
import { fixedGroupFillText, fixedGroupSideText } from '@yunhefc/shared';

/** 仅 strategy=2 返回；其他策略为空数组，C03 保持原样。 */
export function groupingSideRefs(fixed: GroupingFixedGroups | null | undefined): string[] {
  if (!fixed) {
    return [];
  }
  return [fixedGroupSideText('A', fixed.A), fixedGroupSideText('B', fixed.B)].filter(
    (text) => text.length > 0,
  );
}

export function groupingFillRows(fills: FixedGroupFill[] | null | undefined): string[] {
  return (fills ?? []).map(fixedGroupFillText);
}
