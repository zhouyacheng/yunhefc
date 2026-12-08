import { FIXEDGROUP_VIEW_ANY, hasPermission } from '@yunhefc/permissions';
import type { User } from '@yunhefc/shared';

import { isPending } from '../auth/user-status';

/** 季度固定小组仅登录的正式球员与管理员可见（P-191）；C01 入口与 C17 门禁共用（P-200 自 C04 迁入）。 */
export function fixedGroupVisible(user: User | null, permissions: string[]): boolean {
  return (
    user !== null && !isPending(user.status) && hasPermission(permissions, FIXEDGROUP_VIEW_ANY)
  );
}
