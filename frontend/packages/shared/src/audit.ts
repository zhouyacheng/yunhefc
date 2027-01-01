/** AUD-01 响应中的操作人（05 §3.11）；有用户 ID 时 name 仍可能为 null。 */
export interface AuditActor {
  id: number | null;
  name: string | null;
}

/** AUD-01 操作日志行；快照已由后端脱敏。 */
export interface AuditLog {
  id: number;
  actor: AuditActor | null;
  action: string;
  targetType: string;
  targetId: number | null;
  beforeRedacted: unknown;
  afterRedacted: unknown;
  requestId: string | null;
  ipMasked: string | null;
  createdAt: string;
  /** 操作时间；旧数据或生产端未上报时为 null。 */
  operatedAt: string | null;
}

/** 已使用的动作码中文标签；未知码按原值展示。 */
export const AUDIT_ACTION_TEXT: Readonly<Record<string, string>> = {
  ACCOUNT_REGISTER: '账号注册',
  ACCOUNT_REACTIVATE: '账号重新入队',
  PASSWORD_RESET: '重置密码',
  PHONE_CHANGE: '更换手机号',
  WECHAT_UNBIND: '解绑微信',
  WECHAT_BIND: '绑定微信',
  USER_APPROVE: '审核用户',
  PLAYER_CREATE: '新增球员',
  PLAYER_CONVERT: '外挂转正',
  PLAYER_DEMOTE: '正式转外挂',
  USER_DISABLE: '停用用户',
  USER_RESTORE: '恢复用户',
  ROLE_CREATE: '新建角色',
  ROLE_RENAME: '重命名角色',
  ROLE_DELETE: '删除角色',
  ROLE_PERMISSIONS_UPDATE: '修改角色权限',
  USER_ROLES_UPDATE: '分配用户角色',
  INVITE_ACCEPT: '接受邀请',
  INVITE_CREATE: '创建邀请',
  INVITE_REVOKE: '撤销邀请',
  INVITE_EXPIRE: '邀请过期',
  MATCH_CREATE: '创建比赛',
  MATCH_UPDATE: '编辑比赛',
  MATCH_STATUS_CHANGE: '修改比赛状态',
  MATCH_POSTPONE: '延期比赛',
  MATCH_RESCHEDULE: '重新排期',
  MATCH_CANCEL: '取消比赛',
  MATCH_DELETE: '删除比赛',
  MATCH_AUTO_STATUS_CHANGE: '自动流转比赛状态',
  ACTIVITY_CREATE: '创建活动',
  ACTIVITY_UPDATE: '编辑活动',
  ACTIVITY_STATUS_CHANGE: '修改活动状态',
  ACTIVITY_AUTO_STATUS_CHANGE: '自动流转活动状态',
  ACTIVITY_SIGNUP_ADD: '补录活动报名',
  ACTIVITY_SIGNUP_REMOVE: '移除活动报名',
  ACTIVITY_DELETE: '删除活动',
  ACTIVITY_SHARE: '分享活动',
  REGISTRATION_ADD: '补录报名',
  REGISTRATION_REMOVE: '移除报名',
  ATTENDANCE_MARK: '标记考勤',
  ATTENDANCE_TEMP: '补录临时到场',
  ATTENDANCE_TEMP_REMOVE: '移除临时到场',
  EVENT_CREATE: '录入事件',
  EVENT_UPDATE: '编辑事件',
  EVENT_DELETE: '删除事件',
  SCORE_UPDATE: '更新比分',
  LINEUP_SAVE: '保存阵容',
  'grouping.generate': '生成分组',
  'grouping.adjust': '调整分组',
  'grouping.save': '保存分组',
  'grouping.clear': '清除分组',
  PLAYER_UPDATE: '编辑球员',
  LEDGER_CREATE: '创建账本流水',
  LEDGER_UPDATE: '编辑账本流水',
  LEDGER_DELETE: '删除账本流水',
  LEDGER_CATEGORY_CREATE: '创建账本分类',
  LEDGER_CATEGORY_UPDATE: '编辑账本分类',
  VOTE_CREATE: '创建投票',
  VOTE_UPDATE: '编辑投票',
  VOTE_DEADLINE: '修改投票截止时间',
  VOTE_CANCEL: '取消投票',
  VOTE_DELETE: '删除投票',
  SPONSOR_CREATE: '创建赞助商',
  SPONSOR_UPDATE: '编辑赞助商',
  SPONSOR_MOVE: '调整赞助商顺序',
  SPONSOR_DELETE: '删除赞助商',
  MESSAGE_CREATE: '创建公共消息',
  MESSAGE_UPDATE: '编辑公共消息',
  MESSAGE_DELETE: '删除公共消息',
  STATS_IMPORT_CREATE: '创建历史排行榜数据',
  STATS_IMPORT_UPDATE: '编辑历史排行榜数据',
  STATS_IMPORT_DELETE: '删除历史排行榜数据',
  SETTINGS_UPDATE: '修改系统设置',
  SCHEDULED_JOB_UPDATE: '修改定时任务',
  FIXED_GROUP_GENERATE: '生成固定小组',
  FIXED_GROUP_ADJUST: '调整固定小组',
  FIXED_GROUP_PUBLISH: '公示固定小组',
  FIXED_GROUP_SWAP: '互换固定小组',
};

/** 21 个对象类型中文标签；未知码按原值展示。 */
export const AUDIT_TARGET_TYPE_TEXT: Readonly<Record<string, string>> = {
  USER: '用户',
  ROLE: '角色',
  PLAYER: '球员',
  INVITE: '邀请',
  MATCH: '比赛',
  ACTIVITY: '活动',
  ACTIVITY_SIGNUP: '活动报名',
  LEDGER_ENTRY: '账本流水',
  LEDGER_CATEGORY: '账本分类',
  VOTE: '投票',
  SPONSOR: '赞助商',
  MESSAGE: '公共消息',
  STATS_IMPORT: '历史排行榜数据',
  REGISTRATION: '报名',
  ATTENDANCE: '考勤',
  EVENT: '事件',
  LINEUP: '阵容',
  team_match: '队内赛',
  SETTINGS: '系统设置',
  SCHEDULED_JOB: '定时任务',
  FIXED_GROUP_CYCLE: '固定小组周期',
};

export function auditActionText(code: string): string {
  return AUDIT_ACTION_TEXT[code] ?? code;
}

export function auditTargetTypeText(code: string): string {
  return AUDIT_TARGET_TYPE_TEXT[code] ?? code;
}

/** 展开行快照为空（null 或空对象）时统一按「无变更快照」展示。 */
export function isEmptySnapshot(value: unknown): boolean {
  if (value === null || value === undefined) {
    return true;
  }
  if (typeof value === 'object') {
    return Object.keys(value as Record<string, unknown>).length === 0;
  }
  return false;
}
