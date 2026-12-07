import { describe, expect, it } from 'vitest';

import { fixedGroupSelectionError, pairingHint, pairingUsageCount } from './fixed-groups';

const groups = [1, 2, 3, 4, 5, 6].map((id) => ({ id }));

describe('fixedGroupSelectionError', () => {
  it('requires one to four groups per side', () => {
    expect(fixedGroupSelectionError({ A: [], B: [3, 4] }, groups)).toBe('每队需选择 1–4 个固定组。');
    expect(fixedGroupSelectionError({ A: [1, 2], B: [] }, groups)).toBe('每队需选择 1–4 个固定组。');
    expect(fixedGroupSelectionError({ A: [1, 2, 3, 4, 5], B: [6] }, groups)).toBe(
      '每队需选择 1–4 个固定组。',
    );
  });

  it('rejects duplicates across sides and unknown groups', () => {
    expect(fixedGroupSelectionError({ A: [1, 2], B: [2, 3] }, groups)).toBe(
      '固定组不能重复选择。',
    );
    expect(fixedGroupSelectionError({ A: [1, 1], B: [2] }, groups)).toBe('固定组不能重复选择。');
    expect(fixedGroupSelectionError({ A: [1, 2], B: [3, 99] }, groups)).toBe(
      '固定组不属于当前已公示周期，请刷新后重试。',
    );
  });

  it('requires at least two groups in the published cycle', () => {
    expect(fixedGroupSelectionError({ A: [1], B: [2] }, groups.slice(0, 1))).toBe(
      '当前周期固定组不足 2 个，无法使用按固定小组策略。',
    );
  });

  it('accepts four distinct known groups per side', () => {
    expect(fixedGroupSelectionError({ A: [1, 2, 3, 4], B: [5, 6] }, groups)).toBeNull();
  });

  it('accepts one to three groups per side', () => {
    expect(fixedGroupSelectionError({ A: [1], B: [2] }, groups)).toBeNull();
    expect(fixedGroupSelectionError({ A: [1, 2], B: [3, 4] }, groups)).toBeNull();
    expect(fixedGroupSelectionError({ A: [1, 2, 3], B: [4, 5, 6] }, groups)).toBeNull();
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
