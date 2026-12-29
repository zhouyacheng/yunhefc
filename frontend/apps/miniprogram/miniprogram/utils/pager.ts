/** 分页控件与 Web C02 对齐：每页条数可选 10/20/50/100，页码最多显示 5 个。 */
export const PAGE_SIZE_OPTIONS = [10, 20, 50, 100] as const;
export const PAGE_SIZE_LABELS = PAGE_SIZE_OPTIONS.map((size) => `${size}条/页`);
const PAGE_NUMBER_WINDOW = 5;

export interface PagerState<T> {
  items: T[];
  total: number;
  page: number;
  pageSize: number;
  totalPages: number;
  pageNumbers: number[];
  pageSizeIndex: number;
  loading: boolean;
  loaded: boolean;
  error: string;
}

export function pageSizeIndexOf(size: number): number {
  const index = (PAGE_SIZE_OPTIONS as readonly number[]).indexOf(size);
  return index >= 0 ? index : 0;
}

export function createPagerState<T>(pageSize: number): PagerState<T> {
  return {
    items: [],
    total: 0,
    page: 1,
    pageSize,
    totalPages: 0,
    pageNumbers: [],
    pageSizeIndex: pageSizeIndexOf(pageSize),
    loading: false,
    loaded: false,
    error: '',
  };
}

/** 与 Vant Pagination 相同的滑动窗口：当前页尽量居中，靠边时贴齐，无省略号。 */
export function pageNumbersOf(page: number, totalPages: number): number[] {
  const count = Math.min(PAGE_NUMBER_WINDOW, totalPages);
  if (count <= 0) {
    return [];
  }
  const maxStart = totalPages - count + 1;
  const start = Math.min(Math.max(1, page - Math.floor(count / 2)), maxStart);
  return Array.from({ length: count }, (_, index) => start + index);
}
