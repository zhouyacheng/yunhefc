import { describe, expect, it } from 'vitest';

import { positiveId, seasonYear } from '../miniprogram/utils/query';

describe('positiveId', () => {
  it('accepts positive integers and arrays', () => {
    expect(positiveId('12')).toBe(12);
    expect(positiveId(['12'])).toBe(12);
    expect(positiveId(0)).toBeNull();
    expect(positiveId('-1')).toBeNull();
    expect(positiveId('abc')).toBeNull();
    expect(positiveId(undefined)).toBeNull();
  });
});

describe('seasonYear', () => {
  it('accepts four-digit years and falls back otherwise', () => {
    expect(seasonYear('2025', '2026')).toBe('2025');
    expect(seasonYear(' 2025 ', '2026')).toBe('2025');
    expect(seasonYear('26', '2026')).toBe('2026');
    expect(seasonYear(undefined, '2026')).toBe('2026');
  });
});
