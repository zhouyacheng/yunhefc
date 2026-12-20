/** 内容图片（封面/相册封面）加载失败记录：模板据此回退占位文案。 */
export type BrokenCovers = Record<string, true>;

export function showCover(broken: BrokenCovers, url: string | null): boolean {
  return !!url && !broken[url];
}

export function markCoverBroken(broken: BrokenCovers, url: string | null): void {
  if (url) {
    broken[url] = true;
  }
}
