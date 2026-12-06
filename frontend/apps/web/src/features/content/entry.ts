import type { MatchSummary, SeasonMatch } from '@yunhefc/shared';
import { matchAlbumTitle } from '@yunhefc/shared';
import type { Router } from 'vue-router';

import { createAlbum, listAlbums } from './api';
import { defaultAlbumTitle } from './presentation';

export type ContentOwnerEntry =
  | { match: Pick<MatchSummary, 'id' | 'title'> & SeasonMatch }
  | { activityId: number; title: string };

interface AlbumEntryPlan {
  query: { matchId: number } | { activityId: number };
  title: string;
}

function albumEntryPlan(owner: ContentOwnerEntry): AlbumEntryPlan {
  if ('match' in owner) {
    return {
      query: { matchId: owner.match.id },
      title: matchAlbumTitle(owner.match, owner.match.title),
    };
  }
  return { query: { activityId: owner.activityId }, title: defaultAlbumTitle(owner.title) };
}

/**
 * C03/C12 头部「照片」入口：有相册进入按归属过滤的相册列表，
 * 无相册时自动创建默认相册并进入相册详情（02 §5.3、§5.13）。
 */
export async function openRelatedAlbum(router: Router, owner: ContentOwnerEntry): Promise<void> {
  const { query, title } = albumEntryPlan(owner);
  const existing = await listAlbums({ ...query, page: 1, pageSize: 10 });
  if (existing.total > 0) {
    await router.push({ path: '/posts', query: { tab: 'albums', ...query } });
    return;
  }
  const album = await createAlbum({ title, ...query });
  await router.push(`/posts/albums/${album.id}`);
}
