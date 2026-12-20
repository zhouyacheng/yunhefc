/** 管理端列表「创建人」展示口径（与操作日志操作人一致：系统标记 → 姓名 → 用户 #ID → 空占位）。 */

export const CREATOR_EMPTY_TEXT = '—';

export const CREATOR_SYSTEM_TEXT = '系统';

export interface CreatorRef {
  name?: string | null;
  userId?: number | null;
  /** 系统创建/生成（如系统自动建赛、定时任务、内置任务）。 */
  system?: boolean;
}

export function creatorDisplayText(creator: CreatorRef): string {
  if (creator.system) {
    return CREATOR_SYSTEM_TEXT;
  }
  if (creator.name) {
    return creator.name;
  }
  if (creator.userId !== null && creator.userId !== undefined) {
    return `用户 #${creator.userId}`;
  }
  return CREATOR_EMPTY_TEXT;
}
