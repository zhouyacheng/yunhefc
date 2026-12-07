import type { FixedGroupPublic } from '@yunhefc/shared';
import { describe, expect, it } from 'vitest';

import { loadFixedGroupBoard } from './load';

const empty: FixedGroupPublic = {
  quarter: null,
  publishedAt: null,
  statsWindow: null,
  groups: [],
  pool: [],
};

describe('loadFixedGroupBoard', () => {
  it('renders data when FGR-01 succeeds', async () => {
    const result = await loadFixedGroupBoard(async () => ({
      ...empty,
      quarter: '2027Q1',
      publishedAt: '2026-12-15T10:00:00+08:00',
      statsWindow: { start: '2026-09-01', end: '2026-12-15' },
    }));
    expect(result.error).toBe('');
    expect(result.board?.hasPublished).toBe(true);
    expect(result.board?.quarterText).toBe('2027Q1');
  });

  it('keeps the unpublished empty state', async () => {
    const result = await loadFixedGroupBoard(async () => empty);
    expect(result.error).toBe('');
    expect(result.board?.hasPublished).toBe(false);
    expect(result.board?.groups).toEqual([]);
  });

  it('returns a retryable error when the request fails', async () => {
    const result = await loadFixedGroupBoard(async () => {
      throw new Error('network');
    });
    expect(result).toEqual({ board: null, error: '固定小组加载失败，请稍后重试' });
  });
});
