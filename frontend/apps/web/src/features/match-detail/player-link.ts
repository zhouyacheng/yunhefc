import { currentShanghaiSeason, playerMatchesPath } from '../team/query';

export interface MatchPlayerLinkProps {
  to?: string;
  'aria-label'?: string;
}

export interface MatchPlayerLinkOptions {
  /** 比赛赛季；空值回退当前上海赛季。 */
  season: string;
  /** 外挂不进入公开球员页（PLR-10 仅返回正式且 ACTIVE）。 */
  guestIds: ReadonlySet<number>;
}

/** 外挂不进入公开球员页，名单/阵容/分组共用的可跳转判断。 */
export function isPublicPlayer(guestIds: ReadonlySet<number>, playerId: number): boolean {
  return !guestIds.has(playerId);
}

/** 比赛详情名单/阵容/分组共用的 C18 链接属性；外挂返回空对象保持纯展示。 */
export function matchPlayerLinkProps(
  player: { id: number; name: string },
  options: MatchPlayerLinkOptions,
): MatchPlayerLinkProps {
  if (!isPublicPlayer(options.guestIds, player.id)) {
    return {};
  }
  return {
    to: playerMatchesPath(player.id, options.season || currentShanghaiSeason()),
    'aria-label': `${player.name} 的比赛数据`,
  };
}
