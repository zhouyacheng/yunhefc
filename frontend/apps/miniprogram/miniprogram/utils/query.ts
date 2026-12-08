/** 查询参数中的正整数 ID；非法时返回 null。 */
export function positiveId(value: unknown): number | null {
  const raw = Array.isArray(value) ? value[0] : value;
  const parsed = Number(raw);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}

/** 查询参数中的四位赛季；缺失或非法时返回 fallback。 */
export function seasonYear(value: unknown, fallback: string): string {
  const raw = Array.isArray(value) ? value[0] : value;
  const season = typeof raw === 'string' ? raw.trim() : '';
  return /^\d{4}$/.test(season) ? season : fallback;
}
