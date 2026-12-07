/** C17 公示加载：成功→视图，失败→页面提示（FGR-01）。 */
import type { FixedGroupPublic } from '@yunhefc/shared';

import { buildFixedGroupBoard, type FixedGroupBoardView } from './presentation';

export interface FixedGroupLoadResult {
  board: FixedGroupBoardView | null;
  error: string;
}

export async function loadFixedGroupBoard(
  fetchCurrent: () => Promise<FixedGroupPublic>,
): Promise<FixedGroupLoadResult> {
  try {
    return { board: buildFixedGroupBoard(await fetchCurrent()), error: '' };
  } catch {
    return { board: null, error: '固定小组加载失败，请稍后重试' };
  }
}
