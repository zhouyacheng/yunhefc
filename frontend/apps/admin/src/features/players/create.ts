import type { PlayerProfileInput } from '@yunhefc/shared';
import { passwordError, playerProfileError, phoneError } from '@yunhefc/shared';

/** 管理端新增球员表单；档案字段与 PLR-06 共用。 */
export interface PlayerCreateForm extends Omit<PlayerProfileInput, 'remark'> {
  phone: string;
  password: string;
  type: number;
  remark: string;
}

/** PLR-11 请求体：空地区与备注转为 null。 */
export interface PlayerCreatePayload extends Omit<PlayerCreateForm, 'region' | 'remark'> {
  region: string | null;
  remark: string | null;
}

export const DEFAULT_PLAYER_SKILL = 3;

/** PLR-11 前端校验，与后端请求约束保持一致。 */
export function playerCreateError(input: PlayerCreateForm): string | null {
  const phoneIssue = phoneError(input.phone);
  if (phoneIssue) {
    return phoneIssue;
  }
  const passwordIssue = passwordError(input.password);
  if (passwordIssue) {
    return passwordIssue;
  }
  if (input.type !== 0 && input.type !== 1) {
    return '请选择球员类型';
  }
  return playerProfileError(input);
}

export function buildPlayerCreateRequest(input: PlayerCreateForm): PlayerCreatePayload {
  const region = input.region.trim();
  const remark = input.remark.trim();
  return {
    phone: input.phone.trim(),
    password: input.password,
    type: input.type,
    name: input.name.trim(),
    jersey: input.jersey,
    region: region || null,
    remark: remark || null,
    position: input.position,
    secondaryPosition: input.secondaryPosition,
    thirdPosition: input.thirdPosition,
    skill: input.skill,
  };
}
