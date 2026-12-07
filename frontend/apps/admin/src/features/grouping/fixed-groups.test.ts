import { describe, expect, it } from 'vitest';

import { fixedGroupSelectionError, pairingHint, pairingUsageCount } from './fixed-groups';

const groups = [1, 2, 3, 4, 5, 6].map((id) => ({ id }));

describe('fixedGroupSelectionError', () => {
  it('requires exactly two groups per side', () => {
    expect(fixedGroupSelectionError({ A: [1], B: [3, 4] }, groups)).toBe(
      '每队需选择 2 个固定组（共 4 个）。',
    );
    expect(fixedGroupSelectionError({ A: [1, 2], B: [3] }, groups)).toBe(
      '每队需选择 2 个固定组（共 4 个）。',
    );
  });

  it('rejects duplicates across sides and unknown groups', () => {
    expect(fixedGroupSelectionError({ A: [1, 2], B: [2, 3] }, groups)).toBe('四个固定组不能重复。');
    expect(fixedGroupSelectionError({ A: [1, 2], B: [3, 99] }, groups)).toBe(
      '固定组不属于当前已公示周期，请刷新后重试。',
    );
  });

  it('requires at least four groups in the published cycle', () => {
    expect(fixedGroupSelectionError({ A: [1, 2], B: [3, 4] }, groups.slice(0, 3))).toBe(
      '当前周期固定组不足 4 个，无法使用按固定小组策略。',
    );
  });

  it('accepts four distinct known groups', () => {
    expect(fixedGroupSelectionError({ A: [1, 5], B: [2, 6] }, groups)).toBeNull();
  });
});

describe('pairingUsageCount', () => {
  const pairings = [
    { sideA: [1, 5], sideB: [2, 6] },
    { sideA: [5, 1], sideB: [6, 2] },
    { sideA: [6, 2], sideB: [1, 5] },
    { sideA: [3, 4], sideB: [7, 8] },
  ];

  it('counts the same A/B pairing regardless of order', () => {
    expect(pairingUsageCount(pairings, [1, 5], [2, 6])).toBe(2);
    expect(pairingUsageCount(pairings, [5, 1], [6, 2])).toBe(2);
  });

  it('keeps sides distinct', () => {
    expect(pairingUsageCount(pairings, [2, 6], [1, 5])).toBe(1);
    expect(pairingUsageCount(pairings, [1, 5], [3, 4])).toBe(0);
  });

  it('treats an unused pairing as 较少搭配', () => {
    expect(pairingHint(pairingUsageCount(pairings, [1, 5], [3, 4]))).toBe('较少搭配');
    expect(pairingHint(3)).toBe('已搭配 3 次');
  });
});
