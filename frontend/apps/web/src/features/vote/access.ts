import { VOTE_VIEW_ANY, hasPermission } from '@yunhefc/permissions';
import type { User } from '@yunhefc/shared';

import { isPending } from '../auth/user-status';

/** 投票仅登录的正式球员与管理员可见（P-175）；首页入口与 C15 门禁共用。 */
export function voteVisible(user: User | null, permissions: string[]): boolean {
  return user !== null && !isPending(user.status) && hasPermission(permissions, VOTE_VIEW_ANY);
}
