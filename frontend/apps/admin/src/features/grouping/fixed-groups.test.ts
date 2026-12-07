import { describe, expect, it, vi } from 'vitest';

import {
  decideFixedGroupLoad,
  fixedGroupSelectionError,
  loadPublishedFixedGroups,
  pairingHint,
  pairingUsageCount,
} from './fixed-groups';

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

describe('decideFixedGroupLoad', () => {
  it('uses the match start date quarter', () => {
    expect(decideFixedGroupLoad(true, '2027-02-01 10:00:00')).toEqual({
      quarter: '2027Q1',
      error: '',
    });
  });

  it('does not fall back when the match start time is missing', () => {
    expect(decideFixedGroupLoad(true, null)).toEqual({
      quarter: null,
      error: '比赛开赛时间缺失，无法加载固定小组。',
    });
  });

  it('is idle when no match is selected', () => {
    expect(decideFixedGroupLoad(false, null)).toEqual({ quarter: null, error: '' });
  });
});

describe('loadPublishedFixedGroups', () => {
  it('loads the latest published cycle of the requested quarter and its pairings', async () => {
    const listCycles = vi.fn().mockResolvedValue({ items: [{ id: 7 }] });
    const getCycle = vi.fn().mockResolvedValue({ id: 7 });
    const listPairings = vi.fn().mockResolvedValue({ items: [{ matchId: 3 }] });

    const result = await loadPublishedFixedGroups('2027Q1', {
      listCycles,
      getCycle,
      listPairings,
    });

    expect(listCycles).toHaveBeenCalledWith({
      status: 1,
      quarter: '2027Q1',
      page: 1,
      pageSize: 10,
    });
    expect(getCycle).toHaveBeenCalledWith(7);
    expect(listPairings).toHaveBeenCalledWith(7);
    expect(result).toEqual({ cycle: { id: 7 }, pairings: [{ matchId: 3 }] });
  });

  it('returns an empty cycle without detail reads when the quarter has none', async () => {
    const listCycles = vi.fn().mockResolvedValue({ items: [] });
    const getCycle = vi.fn();
    const listPairings = vi.fn();

    await expect(
      loadPublishedFixedGroups('2027Q1', { listCycles, getCycle, listPairings }),
    ).resolves.toEqual({ cycle: null, pairings: [] });
    expect(getCycle).not.toHaveBeenCalled();
    expect(listPairings).not.toHaveBeenCalled();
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
