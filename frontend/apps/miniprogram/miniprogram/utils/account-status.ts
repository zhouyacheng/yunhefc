// 账号状态编码与后端 UserAccountStatusCodes 对齐：0-待审核；1-正常；2-已注销。
export const ACCOUNT_STATUS_PENDING = 0;
export const ACCOUNT_STATUS_ACTIVE = 1;
export const ACCOUNT_STATUS_DISABLED = 2;

/** 仅正常（ACTIVE）账号参与需要账号状态留痕的操作。 */
export function isActiveAccount(user: { status: number } | null | undefined): boolean {
  return user?.status === ACCOUNT_STATUS_ACTIVE;
}
