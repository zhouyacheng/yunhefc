/** 小程序公开页面路径（分享与跳转共用，避免散落硬编码）。 */
export const PAGE_PATHS = {
  home: '/pages/home/index',
  schedule: '/pages/schedule/index',
  matchDetail: '/pages/match-detail/index',
  team: '/pages/team/index',
  leaderboard: '/pages/leaderboard/index',
  activity: '/pages/activity/index',
  sponsor: '/pages/sponsor/index',
  cooperation: '/packageDashboard/pages/cooperation/index',
  groupingRules: '/pages/grouping-rules/index',
} as const;

/** MP04 比赛详情页路径。 */
export function matchDetailUrl(matchId: number): string {
  return `${PAGE_PATHS.matchDetail}?id=${matchId}`;
}

/** MP09 排行榜路径；无赛季时不带查询参数。 */
export function leaderboardUrl(season?: string): string {
  return season
    ? `${PAGE_PATHS.leaderboard}?season=${encodeURIComponent(season)}`
    : PAGE_PATHS.leaderboard;
}
