/** M11 首页功能菜单显隐配置（05 §3.12 SET-01/02/03、02 §5.1/§5.8/§6.11）。 */
export interface HomeMenuVisibility {
  activities: boolean;
  ledger: boolean;
  posts: boolean;
  sponsors: boolean;
  votes: boolean;
  dashboard: boolean;
  leaderboards: boolean;
  fixedGroups: boolean;
}

/** 菜单键（按 C01/MP06 首页入口顺序）；B09 表单与两端首页共用。 */
export const HOME_MENU_KEYS = [
  'activities',
  'ledger',
  'posts',
  'sponsors',
  'votes',
  'dashboard',
  'leaderboards',
  'fixedGroups',
] as const;

export type HomeMenuKey = (typeof HOME_MENU_KEYS)[number];

export const HOME_MENU_LABELS: Record<HomeMenuKey, string> = {
  activities: '活动',
  ledger: '账本',
  posts: '动态',
  sponsors: '赞助',
  votes: '投票',
  dashboard: '看板',
  leaderboards: '排行榜',
  fixedGroups: '固定小组',
};

/** 默认全部展示；配置缺失、非法或读取失败时使用。 */
export function allHomeMenusVisible(): HomeMenuVisibility {
  return {
    activities: true,
    ledger: true,
    posts: true,
    sponsors: true,
    votes: true,
    dashboard: true,
    leaderboards: true,
    fixedGroups: true,
  };
}

/** SET-03 响应。 */
export interface HomeMenusResponse {
  homeMenus: HomeMenuVisibility;
}
