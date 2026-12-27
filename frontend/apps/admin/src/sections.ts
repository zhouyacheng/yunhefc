import type { AdminSection } from '@yunhefc/permissions';

export type AdminNavGroup = {
  label: string;
  sections: readonly AdminSection[];
};

export type AdminNavItemView = {
  section: AdminSection;
  label: string;
  path: string;
};

export type AdminNavGroupView = {
  label: string;
  items: AdminNavItemView[];
};

// 02 §2.4：运营 / 战术 / 球队 / 系统；组内顺序以设计文档为准。
export const ADMIN_NAV_GROUPS = [
  {
    label: '运营',
    sections: ['matches', 'registrations', 'events', 'activities', 'votes', 'sponsors', 'messages'],
  },
  { label: '战术', sections: ['lineup', 'grouping', 'fixedgroups'] },
  { label: '球队', sections: ['players', 'roles', 'ledger'] },
  { label: '系统', sections: ['invites', 'settings', 'jobs', 'statsimports', 'audit'] },
] as const satisfies readonly AdminNavGroup[];

/** 02 §2.4 路由路径：fixedgroups/statsimports 使用连字符路径，其余与分区同名。 */
export function adminSectionPath(section: AdminSection): string {
  if (section === 'fixedgroups') {
    return '/fixed-groups';
  }
  if (section === 'statsimports') {
    return '/stats-imports';
  }
  return `/${section}`;
}

export const SECTION_LABELS: Record<AdminSection, string> = {
  matches: '比赛管理',
  registrations: '报名/考勤',
  events: '事件/比分',
  lineup: '阵容',
  grouping: '分组',
  players: '球员',
  roles: '角色权限',
  settings: '系统设置',
  jobs: '定时任务',
  audit: '操作日志',
  invites: '邀请管理',
  activities: '活动管理',
  ledger: '账本管理',
  votes: '投票管理',
  sponsors: '赞助管理',
  fixedgroups: '固定小组',
  messages: '消息中心',
  statsimports: '历史排行榜',
};
