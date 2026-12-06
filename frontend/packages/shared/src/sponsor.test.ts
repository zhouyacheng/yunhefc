import { describe, expect, it } from 'vitest';

import {
  SPONSOR_TIERS,
  hasSponsorDescription,
  isSponsorTier,
  sponsorTierName,
} from './sponsor';

describe('sponsor tiers', () => {
  it('keeps the fixed 0/1/2 order and Chinese display names', () => {
    expect(SPONSOR_TIERS.map((tier) => tier.code)).toEqual([0, 1, 2]);
    expect(SPONSOR_TIERS.map((tier) => tier.name)).toEqual([
      '白金赞助',
      '黄金赞助',
      '特别支持',
    ]);
  });

  it('maps tier codes to Chinese names and rejects unknown codes', () => {
    expect(sponsorTierName(0)).toBe('白金赞助');
    expect(sponsorTierName(2)).toBe('特别支持');
    expect(sponsorTierName(9)).toBe('未知等级');
    expect(isSponsorTier(0)).toBe(true);
    expect(isSponsorTier(3)).toBe(false);
  });
});

describe('hasSponsorDescription', () => {
  it('treats empty and blank descriptions as absent', () => {
    expect(hasSponsorDescription({ description: '' })).toBe(false);
    expect(hasSponsorDescription({ description: '   ' })).toBe(false);
    expect(hasSponsorDescription({ description: '长期支持' })).toBe(true);
  });
});
