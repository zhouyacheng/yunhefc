/** M21 球队看板 C 端接口封装（05 §3.22 DBD-01）；页面不直接拼请求。 */
import type { TeamDashboard } from '@yunhefc/shared';

import { api } from '../../api/client';

export function getTeamDashboard(): Promise<TeamDashboard> {
  return api.get<TeamDashboard>('/team/dashboard');
}
