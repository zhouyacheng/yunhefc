/** B15 表单纯逻辑（02 §6.17、05 §3.20 SPA-03/04/06）；页面与单测共用。 */
import type { SponsorAdminSummary } from '@yunhefc/shared';
import {
  SPONSOR_DESCRIPTION_MAX,
  SPONSOR_LOGO_MAX_BYTES,
  SPONSOR_NAME_MAX,
  SPONSOR_TIERS,
} from '@yunhefc/shared';

export const SPONSOR_TIER_OPTIONS: ReadonlyArray<{ value: number; label: string }> =
  SPONSOR_TIERS.map((tier) => ({ value: tier.code, label: tier.name }));

export interface SponsorFormState {
  name: string;
  tier: number;
  description: string;
}

export type SponsorFormErrorField = 'name' | 'description' | 'logo';

export function emptySponsorForm(): SponsorFormState {
  return { name: '', tier: 0, description: '' };
}

export function sponsorFormOf(row: SponsorAdminSummary): SponsorFormState {
  return { name: row.name, tier: row.tier, description: row.description };
}

/** SPA-06 前端预检：仅 JPEG/PNG/WebP、单张 ≤5 MiB；后端仍按文件头复检。 */
export function validateSponsorLogo(file: File): string | null {
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    return 'Logo 仅支持 JPEG/PNG/WebP';
  }
  if (file.size > SPONSOR_LOGO_MAX_BYTES) {
    return 'Logo 不能超过 5MB';
  }
  return null;
}

/** 字段级校验；键名与 05 SPA-03/04 的 40001 details 字段一致。 */
export function sponsorFormErrors(
  form: SponsorFormState,
  hasLogo: boolean,
): Partial<Record<SponsorFormErrorField, string>> {
  const errors: Partial<Record<SponsorFormErrorField, string>> = {};
  const name = form.name.trim();
  if (!name) {
    errors.name = '请输入赞助商名称';
  } else if (name.length > SPONSOR_NAME_MAX) {
    errors.name = `名称不能超过 ${SPONSOR_NAME_MAX} 字`;
  }
  if (form.description.trim().length > SPONSOR_DESCRIPTION_MAX) {
    errors.description = `简介不能超过 ${SPONSOR_DESCRIPTION_MAX} 字`;
  }
  if (!hasLogo) {
    errors.logo = '请上传 Logo';
  }
  return errors;
}

export function createSponsorBody(form: SponsorFormState, logoObjectKey: string) {
  return {
    name: form.name.trim(),
    tier: form.tier,
    description: form.description.trim() || null,
    logoObjectKey,
  };
}

/** 编辑总是提交 name/tier/description（空简介即清空）；换图时才带 logoObjectKey。 */
export function updateSponsorBody(form: SponsorFormState, logoObjectKey: string | null) {
  return {
    name: form.name.trim(),
    tier: form.tier,
    description: form.description.trim() || null,
    ...(logoObjectKey ? { logoObjectKey } : {}),
  };
}
