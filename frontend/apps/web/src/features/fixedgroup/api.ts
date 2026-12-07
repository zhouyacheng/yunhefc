/** M20 季度固定小组 C 端接口封装（05 §3.21 FGR-01）；页面不直接拼请求。 */
import type { FixedGroupPublic } from '@yunhefc/shared';

import { api } from '../../api/client';

/** FGR-01：当前已公示周期；无已公示时 quarter=null、groups/pool 为空。 */
export function getCurrentFixedGroups(): Promise<FixedGroupPublic> {
  return api.get<FixedGroupPublic>('/fixed-groups/current');
}
