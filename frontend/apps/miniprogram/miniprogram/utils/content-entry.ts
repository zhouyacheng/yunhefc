// MP04/MP11 头部「照片」入口：有相册进入按比赛/活动过滤的相册列表，
// 无相册时自动创建默认相册并进入相册详情（02 MP04/MP11、MP14）。
import type { MatchSummary } from '../types/api';
import { createAlbum, listAlbums } from './api-client';
import { defaultAlbumTitle, matchAlbumTitle } from './content';
import type { SeasonMatch } from './presentation';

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

function navigate(url: string): Promise<void> {
  return new Promise<void>((resolve, reject) => {
    wx.navigateTo({
      url,
      success: () => resolve(),
      fail: (error) => reject(new Error(error.errMsg || '页面打开失败')),
    });
  });
}

export async function openRelatedAlbum(owner: ContentOwnerEntry): Promise<void> {
  const { query, title } = albumEntryPlan(owner);
  const existing = await listAlbums({ ...query, page: 1, pageSize: 10 });
  if (existing.total > 0) {
    const param = 'matchId' in query ? `matchId=${query.matchId}` : `activityId=${query.activityId}`;
    await navigate(`/pages/posts/index?tab=albums&${param}`);
    return;
  }
  const album = await createAlbum({ title, ...query });
  await navigate(`/pages/album-detail/index?id=${album.id}`);
}
