import type { Page } from '@yunhefc/shared';

const PAGE_SIZE = 100;

/** 逐页读取直到 total，避免全量集合只取前 100 条。 */
export async function collectAllPages<T>(
  fetchPage: (page: number, pageSize: number) => Promise<Page<T>>,
): Promise<T[]> {
  const items: T[] = [];
  let page = 1;
  for (;;) {
    const result = await fetchPage(page, PAGE_SIZE);
    items.push(...result.items);
    if (result.items.length < PAGE_SIZE || items.length >= result.total) {
      return items;
    }
    page += 1;
  }
}
