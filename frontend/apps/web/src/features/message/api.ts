/** M22 公共消息 C 端接口封装（05 §3.23 MSC-01）；页面不直接拼请求。 */
import type { MessagePublicList } from '@yunhefc/shared';

import { api } from '../../api/client';

/** MSC-01：仅登录可读，返回已发布最多 10 条；可选展示，401 静默不整页跳登录。 */
export function listHomeMessages(): Promise<MessagePublicList> {
  return api.get<MessagePublicList>('/messages', { redirectOnUnauthorized: false });
}
