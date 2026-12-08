import { listMatchSeasons } from './api-client';
import { currentShanghaiMonth } from './datetime';

/** 与 Web currentShanghaiSeason 一致：Asia/Shanghai 当前年份。 */
export function currentSeason(now: number | Date = Date.now()): string {
  const time = typeof now === 'number' ? now : now.getTime();
  return currentShanghaiMonth(time).slice(0, 4) || String(new Date(time).getFullYear());
}

/** 与 Web mergeSeasonOptions 一致：过滤非法值、去重、倒序，并包含当前与已选赛季。 */
export function mergeSeasonOptions(
  items: readonly string[],
  selected: string,
  now: number | Date = Date.now(),
): string[] {
  const seasons = new Set<string>([currentSeason(now), selected]);
  for (const item of items) {
    if (/^\d{4}$/.test(item)) {
      seasons.add(item);
    }
  }
  return [...seasons].sort((a, b) => b.localeCompare(a));
}

/** 读取 MAT-14 赛季选项并合并当前/已选赛季；失败时仍保留本地兜底。 */
export async function fetchSeasonOptions(
  selected: string,
  now: number | Date = Date.now(),
): Promise<string[]> {
  let items: string[] = [];
  try {
    items = await listMatchSeasons();
  } catch {
    // 选项失败不阻塞名单/列表；至少保留当前年份与已选赛季。
  }
  return mergeSeasonOptions(items, selected, now);
}
