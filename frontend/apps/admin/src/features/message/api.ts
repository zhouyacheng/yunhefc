/** M22 公共消息接口封装（05 §3.23 MSC-02~05）；页面不直接拼请求。写接口统一带 Idempotency-Key。 */
import { newIdempotencyKey } from '@yunhefc/api-client';
import type {
  MessageAdminSummary,
  MessageDeleteResult,
  Page,
} from '@yunhefc/shared';

import { api } from '../../api/client';

export interface MessageListQuery {
  status?: number;
  keyword?: string;
  page: number;
  pageSize: number;
}

/** MSC-02：管理端分页；status 0/1/2，keyword 匹配标题/正文。 */
export function listMessages(query: MessageListQuery): Promise<Page<MessageAdminSummary>> {
  return api.get<Page<MessageAdminSummary>>('/messages', {
    query: {
      ...(query.status === undefined ? {} : { status: query.status }),
      ...(query.keyword?.trim() ? { keyword: query.keyword.trim() } : {}),
      page: query.page,
      pageSize: query.pageSize,
    },
  });
}

export interface MessageCreateBody {
  title: string;
  content: string;
  status: number;
}

/** MSC-03：新建草稿或直接发布。 */
export function createMessage(body: MessageCreateBody): Promise<MessageAdminSummary> {
  return api.post<MessageAdminSummary>('/messages', body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

export interface MessageUpdateBody {
  title?: string;
  content?: string;
  status?: number;
}

/** MSC-04：部分更新；发布/下架通过 status 提交。 */
export function updateMessage(
  id: number,
  body: MessageUpdateBody,
): Promise<MessageAdminSummary> {
  return api.patch<MessageAdminSummary>(`/messages/${id}`, body, {
    idempotencyKey: newIdempotencyKey(),
  });
}

/** MSC-05：伪删除任意状态消息。 */
export function deleteMessage(id: number): Promise<MessageDeleteResult> {
  return api.delete<MessageDeleteResult>(`/messages/${id}`, undefined, {
    idempotencyKey: newIdempotencyKey(),
  });
}
