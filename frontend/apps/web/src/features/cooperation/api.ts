/** C20 相互配合（助攻）接口封装（05 §3.24 COOP-01）；公开只读，不做登录门禁。 */
import type { CooperationView } from '@yunhefc/shared';

import { api } from '../../api/client';

export function getCooperation(): Promise<CooperationView> {
  return api.get<CooperationView>('/team/cooperation', { redirectOnUnauthorized: false });
}
