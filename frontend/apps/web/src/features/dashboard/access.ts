import { DASHBOARD_VIEW_ANY, hasPermission } from '@yunhefc/permissions';
import type { User } from '@yunhefc/shared';

import { isPending } from '../auth/user-status';

/** 球队看板仅持 dashboard:view:any 的正式球员与管理员可见（P-210）；首页入口与 C19 门禁共用。 */
export function dashboardVisible(user: User | null, permissions: string[]): boolean {
  return user !== null && !isPending(user.status) && hasPermission(permissions, DASHBOARD_VIEW_ANY);
}
