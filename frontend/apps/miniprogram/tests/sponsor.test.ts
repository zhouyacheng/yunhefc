import { describe, expect, it } from 'vitest';

import { sponsorTierName, toSponsorGroups } from '../miniprogram/utils/sponsor';

describe('sponsor view', () => {
  it('maps tier codes to Chinese names', () => {
    expect(sponsorTierName(0)).toBe('白金赞助');
    expect(sponsorTierName(1)).toBe('黄金赞助');
    expect(sponsorTierName(2)).toBe('特别支持');
    expect(sponsorTierName(9)).toBe('未知等级');
  });

  it('keeps API group order and derives description visibility', () => {
    const groups = toSponsorGroups({
      groups: [
        {
          tier: 0,
          tierLabel: 'PLATINUM',
          items: [
            {
              id: 1,
              name: '云河体育',
              tier: 0,
              tierLabel: 'PLATINUM',
              logoUrl: 'mock://oss/1.png',
              description: ' 长期支持 ',
            },
          ],
        },
        {
          tier: 2,
          tierLabel: 'SPECIAL_SUPPORT',
          items: [
            {
              id: 2,
              name: '老街咖啡',
              tier: 2,
              tierLabel: 'SPECIAL_SUPPORT',
              logoUrl: 'mock://oss/2.png',
              description: '   ',
            },
          ],
        },
      ],
    });

    expect(groups.map((group) => group.name)).toEqual(['白金赞助', '特别支持']);
    expect(groups[0].items[0]).toMatchObject({
      name: '云河体育',
      description: '长期支持',
      hasDescription: true,
      logoBroken: false,
    });
    expect(groups[1].items[0]).toMatchObject({ hasDescription: false });
  });
});
