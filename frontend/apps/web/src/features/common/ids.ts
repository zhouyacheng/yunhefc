/** 路由/查询参数中的正整数 ID；非法时返回 null。 */
export function toPositiveId(value: unknown): number | null {
  const raw = Array.isArray(value) ? value[0] : value;
  const parsed = Number(raw);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}
