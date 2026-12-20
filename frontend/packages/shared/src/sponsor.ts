/** 赞助域共享类型与展示口径（05 §3.20 SPA-01~07、02 §5.17/§6.17、P-187）。 */

export const SPONSOR_NAME_MAX = 50;
export const SPONSOR_DESCRIPTION_MAX = 500;
export const SPONSOR_LOGO_MAX_BYTES = 5_242_880;

export const SPONSOR_TIERS = [
  { code: 0, name: '白金赞助' },
  { code: 1, name: '黄金赞助' },
  { code: 2, name: '特别支持' },
] as const;

export type SponsorTierCode = (typeof SPONSOR_TIERS)[number]['code'];

export function isSponsorTier(value: number): value is SponsorTierCode {
  return SPONSOR_TIERS.some((tier) => tier.code === value);
}

/** API 的 tierLabel 为英文枚举名（05 §2.8）；中文展示统一由本函数映射。 */
export function sponsorTierName(tier: number): string {
  return SPONSOR_TIERS.find((entry) => entry.code === tier)?.name ?? '未知等级';
}

export interface SponsorPublic {
  id: number;
  name: string;
  tier: number;
  tierLabel: string;
  logoUrl: string;
  description: string;
}

export interface SponsorTierGroup {
  tier: number;
  tierLabel: string;
  items: SponsorPublic[];
}

export interface SponsorPublicList {
  groups: SponsorTierGroup[];
}

export interface SponsorAdminSummary {
  id: number;
  name: string;
  tier: number;
  tierLabel: string;
  logoUrl: string;
  description: string;
  sortOrder: number;
  createdBy: number;
  createdByName: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface SponsorAdminList {
  items: SponsorAdminSummary[];
}

export interface SponsorImageView {
  objectKey: string;
  signedUrl: string;
}

export interface SponsorDeleteResult {
  deleted: boolean;
}

/** 简介空字符串表示无简介；空白同样视为无。 */
export function hasSponsorDescription(sponsor: Pick<SponsorPublic, 'description'>): boolean {
  return sponsor.description.trim().length > 0;
}
