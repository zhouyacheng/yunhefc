/** M19 赞助 C 端接口封装（05 §3.20 SPA-01）；页面不直接拼请求。 */
import type { SponsorPublicList } from '@yunhefc/shared';

import { api } from '../../api/client';

/** SPA-01：公开赞助墙，免登录；只返回非空等级分组。 */
export function listSponsors(): Promise<SponsorPublicList> {
  return api.get<SponsorPublicList>('/sponsors');
}
