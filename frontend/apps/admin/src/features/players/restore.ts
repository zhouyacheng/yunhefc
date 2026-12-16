import type { PlayerProfileInput } from '@yunhefc/shared';
import { passwordError, playerProfileError } from '@yunhefc/shared';

/** PLR-12 恢复表单；档案字段与 PLR-06/PLR-11 共用。 */
export interface PlayerRestoreForm extends Omit<PlayerProfileInput, 'remark'> {
  type: number;
  password: string;
  remark: string;
  reason: string;
}

/** PLR-12 请求体：空地区与备注转为 null，密码留空不提交。 */
export interface PlayerRestorePayload
  extends Omit<PlayerRestoreForm, 'region' | 'remark' | 'password'> {
  password?: string;
  region: string | null;
  remark: string | null;
}

export const MAX_RESTORE_REASON_LENGTH = 200;

/** PLR-12 前端校验，与后端请求约束保持一致。 */
export function playerRestoreError(input: PlayerRestoreForm): string | null {
  if (input.type !== 0 && input.type !== 1) {
    return '请选择球员类型';
  }
  if (input.password) {
    const passwordIssue = passwordError(input.password);
    if (passwordIssue) {
      return passwordIssue;
    }
  }
  const profileIssue = playerProfileError(input);
  if (profileIssue) {
    return profileIssue;
  }
  const reason = input.reason.trim();
  if (!reason) {
    return '请输入恢复原因';
  }
  if (reason.length > MAX_RESTORE_REASON_LENGTH) {
    return `恢复原因不能超过 ${MAX_RESTORE_REASON_LENGTH} 字`;
  }
  return null;
}

export function buildPlayerRestoreRequest(input: PlayerRestoreForm): PlayerRestorePayload {
  const region = input.region.trim();
  const remark = input.remark.trim();
  const payload: PlayerRestorePayload = {
    type: input.type,
    reason: input.reason.trim(),
    name: input.name.trim(),
    jersey: input.jersey,
    region: region || null,
    remark: remark || null,
    position: input.position,
    secondaryPosition: input.secondaryPosition,
    thirdPosition: input.thirdPosition,
    skill: input.skill,
  };
  if (input.password !== '') {
    payload.password = input.password;
  }
  return payload;
}
