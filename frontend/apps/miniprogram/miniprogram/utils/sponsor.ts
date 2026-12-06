// M19 赞助：等级中文名与页面展示派生态（05 §3.20 SPA-01、02 MP18）。
// 小程序不依赖 workspace 包，保持与 packages/shared/src/sponsor.ts 同值；服务端仍是权威。
import type { SponsorPublicList } from '../types/api';

export const SPONSOR_TIER_NAMES: Readonly<Record<number, string>> = {
  0: '白金赞助',
  1: '黄金赞助',
  2: '特别支持',
};

export function sponsorTierName(tier: number): string {
  return SPONSOR_TIER_NAMES[tier] ?? '未知等级';
}

export interface SponsorCardView {
  id: number;
  name: string;
  logoUrl: string;
  description: string;
  hasDescription: boolean;
  logoBroken: boolean;
}

export interface SponsorGroupView {
  tier: number;
  name: string;
  items: SponsorCardView[];
}

/** API 按等级返回非空分组；这里只补中文名与展示字段，不改变顺序。 */
export function toSponsorGroups(data: SponsorPublicList): SponsorGroupView[] {
  return data.groups.map((group) => ({
    tier: group.tier,
    name: sponsorTierName(group.tier),
    items: group.items.map((item) => {
      const description = String(item.description ?? '').trim();
      return {
        id: item.id,
        name: item.name,
        logoUrl: item.logoUrl,
        description,
        hasDescription: description.length > 0,
        logoBroken: false,
      };
    }),
  }));
}
