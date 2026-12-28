/** PLR-13 转为外挂表单；原因必填并写入审计。 */
export const MAX_DEMOTE_REASON_LENGTH = 200;

export interface PlayerDemotePayload {
  reason: string;
}

/** PLR-13 前端校验，与后端请求约束保持一致。 */
export function playerDemoteError(reason: string): string | null {
  const trimmed = reason.trim();
  if (!trimmed) {
    return '请输入转为外挂原因';
  }
  if (trimmed.length > MAX_DEMOTE_REASON_LENGTH) {
    return `转为外挂原因不能超过 ${MAX_DEMOTE_REASON_LENGTH} 字`;
  }
  return null;
}

export function buildPlayerDemoteRequest(reason: string): PlayerDemotePayload {
  return { reason: reason.trim() };
}
