/** 公共消息共享类型与展示口径（05 §3.23 MSC-01~05、02 §5.1/§5.8/§6.20、P-224）。 */

export const MESSAGE_TITLE_MAX = 128;
export const MESSAGE_CONTENT_MAX = 2000;

export const MESSAGE_STATUS_TEXT: Readonly<Record<number, string>> = {
  0: '草稿',
  1: '已发布',
  2: '已下架',
};

/** 后端 statusLabel 为英文枚举名（05 §2.8）；中文展示统一由本函数映射。 */
export function messageStatusText(status: number): string {
  return MESSAGE_STATUS_TEXT[status] ?? '未知状态';
}

export interface MessagePublic {
  id: number;
  title: string;
  content: string;
  publishedAt: string | null;
}

export interface MessagePublicList {
  items: MessagePublic[];
}

export interface MessageAdminSummary {
  id: number;
  title: string;
  content: string;
  status: number;
  statusLabel: string;
  publishedAt: string | null;
  createdBy: number;
  createdByName: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface MessageDeleteResult {
  deleted: boolean;
}
