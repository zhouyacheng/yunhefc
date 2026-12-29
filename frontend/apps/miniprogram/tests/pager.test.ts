import { describe, expect, it } from 'vitest';

import {
  PAGE_SIZE_LABELS,
  PAGE_SIZE_OPTIONS,
  createPagerState,
  pageNumbersOf,
  pageSizeIndexOf,
} from '../miniprogram/utils/pager';

describe('pager helpers', () => {
  it('offers the same page sizes as Web C02', () => {
    expect([...PAGE_SIZE_OPTIONS]).toEqual([10, 20, 50, 100]);
    expect(PAGE_SIZE_LABELS).toEqual(['10条/页', '20条/页', '50条/页', '100条/页']);
    expect(pageSizeIndexOf(20)).toBe(1);
    expect(pageSizeIndexOf(30)).toBe(0);
  });

  it('creates an empty pager state with the default page size', () => {
    expect(createPagerState(10)).toEqual({
      items: [],
      total: 0,
      page: 1,
      pageSize: 10,
      totalPages: 0,
      pageNumbers: [],
      pageSizeIndex: 0,
      loading: false,
      loaded: false,
      error: '',
    });
  });

  it('shows all pages when total pages fit the window', () => {
    expect(pageNumbersOf(1, 0)).toEqual([]);
    expect(pageNumbersOf(1, 1)).toEqual([1]);
    expect(pageNumbersOf(3, 5)).toEqual([1, 2, 3, 4, 5]);
  });

  it('slides a 5-page window and clamps at both ends', () => {
    expect(pageNumbersOf(1, 8)).toEqual([1, 2, 3, 4, 5]);
    expect(pageNumbersOf(4, 8)).toEqual([2, 3, 4, 5, 6]);
    expect(pageNumbersOf(8, 8)).toEqual([4, 5, 6, 7, 8]);
  });
});
