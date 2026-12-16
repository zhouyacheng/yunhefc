import { ApiError } from './request';

export const NOT_FOUND = 40401;
export const ACCOUNT_DISABLED = 40104;
export const INVITE_UNAVAILABLE = 40910;
export const VERSION_CONFLICT = 40901;
export const DUPLICATE_REGISTRATION = 40902;
export const CAPACITY_FULL = 40903;
export const MATCH_STATE_CONFLICT = 40905;
export const ACTIVITY_SIGNUP_CONFLICT = 40916;
export const ACTIVITY_STATE_CONFLICT = 40917;
export const ACTIVITY_FULL = 40918;
export const CONTENT_ALBUM_FULL = 40920;
export const VOTE_ALREADY_CLOSED = 40921;
export const GROUPING_MISMATCH = 42203;

/** 这些冲突说明服务端数据已变化，写操作后应静默重载。 */
export function shouldRefreshAfterConflict(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    [VERSION_CONFLICT, DUPLICATE_REGISTRATION, CAPACITY_FULL, MATCH_STATE_CONFLICT].includes(
      error.code,
    )
  );
}

/** 活动报名/状态冲突：版本、已报名、状态变化、满员都应重载详情。 */
export function shouldRefreshAfterActivityConflict(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    [VERSION_CONFLICT, ACTIVITY_SIGNUP_CONFLICT, ACTIVITY_STATE_CONFLICT, ACTIVITY_FULL].includes(
      error.code,
    )
  );
}

/** 投票写冲突：40921 已终态/过截止、40901 版本冲突都应重载详情。 */
export function shouldRefreshAfterVoteConflict(error: unknown): boolean {
  return error instanceof ApiError && [VOTE_ALREADY_CLOSED, VERSION_CONFLICT].includes(error.code);
}

export function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError && error.code === ACCOUNT_DISABLED) {
    return '账号已注销，可通过手机号重新注册入队';
  }
  return error instanceof Error && error.message ? error.message : fallback;
}
