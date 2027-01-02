import type { FixedGroupFill, GroupingFixedGroups } from './fixedgroup';
import { isValidSettingsTime } from './settings';

export type MatchType = 0 | 1 | 2 | 3;
export type MatchStatus = 0 | 1 | 2 | 3 | 4 | 5 | 6;

export const MATCH_STATUS_LOCKED: MatchStatus = 2;
export const MATCH_STATUS_IN_PROGRESS: MatchStatus = 3;
export const MATCH_STATUS_FINISHED: MatchStatus = 4;
export const MATCH_STATUS_POSTPONED: MatchStatus = 5;
export const MATCH_STATUS_CANCELLED: MatchStatus = 6;
export type MatchSide = 0 | 1;

/** 队内赛/训练赛才允许分组与阵容。 */
export function isInternalMatchType(type: MatchType | null | undefined): boolean {
  return type === 1 || type === 2;
}

/** 05 §4 MatchSummary；scoreHome/scoreAway 为最终比分（有计分事件取推导值，否则取兜底值）。 */
export interface MatchSummary {
  id: number;
  title: string;
  type: MatchType;
  typeLabel: string;
  startAt: string;
  endAt: string;
  venue: string;
  round?: number | null;
  season: string;
  homeTeamName: string;
  awayTeamName: string;
  ourSide?: MatchSide | null;
  ourSideLabel?: string | null;
  scoreHome?: number | null;
  scoreAway?: number | null;
  resultText?: string | null;
  status: MatchStatus;
  statusLabel: string;
  totalMatchNo: number;
  seasonMatchNo: number;
  capacity: number;
  guestCapacity: number;
  waitlistCapacity: number;
  confirmedCount: number;
  guestCount: number;
  waitlistCount: number;
}

/** 计分事件（进球/乌龙）推导比分；无计分事件时为 null。 */
export interface DerivedScore {
  scoreHome: number | null;
  scoreAway: number | null;
}

/** 05 §4 MatchDetail。 */
export interface MatchDetail extends MatchSummary {
  format: string;
  competition?: string | null;
  signupDeadline: string;
  cancelLock: string;
  version: number;
  derivedScore?: DerivedScore | null;
  myRegistration?: Registration | null;
}

/**
 * 05 §4 MatchAdmin。后端 MAT-09/MAT-10 的 MatchAdminView 未返回
 * derivedScore/myRegistration，故按实际响应声明为可选。
 */
export type MatchAdmin = Omit<MatchDetail, 'derivedScore' | 'myRegistration'> & {
  includeGuests: boolean;
  manualStatus: boolean;
  statusUpdatedAt?: string | null;
  statusUpdatedBy?: number | null;
  createdBy: number;
  /** 创建人姓名（球员档案姓名）；系统自动建赛或档案缺失时为 null。 */
  createdByName: string | null;
  createdAt: string;
  updatedAt: string;
  derivedScore?: DerivedScore;
  myRegistration?: Registration | null;
};

export interface Score {
  scoreHome: number | null;
  scoreAway: number | null;
  derived?: DerivedScore | null;
}

/** EVT-05 兜底比分修正；仅无计分事件时允许，与赛程编辑共用比赛 version。 */
export interface ScoreUpdate {
  scoreHome: number;
  scoreAway: number;
  version: number;
}

export interface ScoreResponse {
  score: Score;
}

/** MAT-04 请求体。 */
export interface MatchCreate {
  title: string;
  type: MatchType;
  startAt: string;
  endAt: string;
  venue: string;
  homeTeamName: string;
  awayTeamName: string;
  format?: string;
  competition?: string | null;
  season?: string;
  ourSide?: MatchSide;
  capacity?: number;
  guestCapacity?: number;
  waitlistCapacity?: number;
  includeGuests?: boolean;
  scoreHome?: number;
  scoreAway?: number;
}

/** MAT-05 请求体；类型/我方主客不可改；赛季可改（P-43）。 */
export interface MatchUpdate {
  title?: string;
  startAt?: string;
  endAt?: string;
  signupDeadline?: string;
  cancelLock?: string;
  venue?: string;
  competition?: string | null;
  season?: string;
  homeTeamName?: string;
  awayTeamName?: string;
  capacity?: number;
  guestCapacity?: number;
  waitlistCapacity?: number;
  includeGuests?: boolean;
  version: number;
}

export interface Registration {
  id: number;
  playerId: number;
  type: number;
  typeLabel?: string;
  status: number;
  statusLabel?: string;
  registeredAt: string;
  cancelledAt?: string | null;
  active: boolean;
}

export interface RosterPlayer {
  id: number;
  name: string;
  jersey?: number | null;
  position: number;
  positionLabel?: string;
}

/** 报名行球员：在展示字段之外携带星级，考勤行不携带。 */
export interface RegistrationPlayer extends RosterPlayer {
  skill: number;
}

export interface RegistrationRow {
  id: number;
  player: RegistrationPlayer;
  type: number;
  typeLabel?: string;
  status: number;
  statusLabel?: string;
  registeredAt: string;
  cancelledAt?: string | null;
}

/** 05 §4 AttendanceRow：比赛全队考勤行，含球员展示字段与来源。 */
export interface AttendanceRow {
  id: number;
  player: RosterPlayer;
  status: number;
  statusLabel?: string;
  source: number;
  sourceLabel?: string;
  recordedAt: string;
}

export interface RemovalResult extends PromotionResult {
  removed: boolean;
}

export interface Attendance {
  id: number;
  playerId: number;
  status: number;
  statusLabel?: string;
  source: number;
  sourceLabel?: string;
  recordedAt: string;
}

export interface MyRegistration {
  registration: RegistrationRow;
  match: MatchSummary;
}

/** 05 §4 REG-04 本人报名与考勤；未报名或无考勤记录时对应字段为 null。 */
export interface MyMatchRegistration {
  registration?: Registration | null;
  attendance?: Attendance | null;
}

export type EventType = 0 | 1 | 2 | 3 | 4;
export type EventTeam = 0 | 1;
export type EventHalf = 0 | 1;

export interface EventPlayer {
  id: number;
  name: string;
  jersey?: number | null;
  position: number;
  positionLabel?: string;
}

/** 05 §4 Event。 */
export interface MatchEvent {
  id: number;
  type: EventType;
  typeLabel?: string;
  team: EventTeam;
  teamLabel?: string;
  player?: EventPlayer | null;
  assistPlayer?: EventPlayer | null;
  inPlayer?: EventPlayer | null;
  outPlayer?: EventPlayer | null;
  minute: number;
  half: EventHalf;
  halfLabel?: string;
  penalty: boolean;
  createdBy?: number | null;
  updatedAt: string;
  version: number;
}

/** EVT-01 事件时间线；无有效进球/乌龙事件时 derivedScore 为 null（非计分事件仍出现在 items）。 */
export interface EventTimeline {
  items: MatchEvent[];
  derivedScore?: DerivedScore | null;
}

export interface EventCreate {
  type: EventType;
  team: EventTeam;
  playerId?: number | null;
  assistPlayerId?: number | null;
  inPlayerId?: number | null;
  outPlayerId?: number | null;
  minute: number;
  half: EventHalf;
  penalty: boolean;
}

/** EVT-03 部分更新：未出现的字段保持原值。 */
export type EventUpdate = Partial<EventCreate> & { version: number };

export interface EventDeleteResult {
  eventId: number;
  deletedAt: string;
}

export interface PromotionResult {
  promotedPlayerId?: number | null;
  promoted: boolean;
}

export type GroupingTeam = 'A' | 'B';

export type GroupingStrategy = 0 | 1 | 2;

export const GROUPING_STRATEGY_TEXT: Readonly<Record<GroupingStrategy, string>> = {
  0: '按球员星级均衡',
  1: '按位置均衡',
  2: '按固定小组',
};

export function groupingStrategyText(
  code: number | null | undefined,
  fallbackLabel?: string | null,
): string {
  if (code === 0 || code === 1 || code === 2) {
    return GROUPING_STRATEGY_TEXT[code];
  }
  return fallbackLabel || '—';
}

/** 05 §4 GroupedPlayer。 */
export interface GroupedPlayer {
  playerId: number;
  name: string;
  jersey?: number | null;
  position: number;
  manualScore?: number | null;
  autoScore?: number | null;
  finalScore?: number | null;
  /** 是否本队队长；每组至多一位，无队长为 false（P-252）。 */
  captain: boolean;
}

export interface GroupingTeams {
  A: GroupedPlayer[];
  B: GroupedPlayer[];
}

/** 05 §4 GroupingView。 */
export interface GroupingView {
  teams: GroupingTeams;
  diff: number;
  warnings: string[];
  savedAt?: string | null;
  strategy?: number | null;
  strategyLabel?: string | null;
  /** 仅 strategy=2 返回：A/B 两侧的固定组（GRP-01）。 */
  fixedGroups?: GroupingFixedGroups | null;
  /** 仅 strategy=2 返回：从机动池自动补位的来源。 */
  fills?: FixedGroupFill[] | null;
}

/** C 端可见分组口径：已保存（`savedAt` 非空）且 A/B 至少一侧有名单；草稿或空分组返回 null（P-286）。 */
export function savedGroupingOf<T extends Pick<GroupingView, 'savedAt' | 'teams'>>(
  grouping: T | null | undefined,
): T | null {
  return grouping?.savedAt && (grouping.teams.A.length || grouping.teams.B.length)
    ? grouping
    : null;
}

export interface GroupingScores {
  A: number;
  B: number;
  diff: number;
}

export interface GroupingRosterDiff {
  changed: boolean;
  addedPlayerIds: number[];
  removedPlayerIds: number[];
}

/** 05 §4 GroupingAdmin。 */
export interface GroupingAdmin extends GroupingView {
  scores: GroupingScores;
  rosterFingerprint: string | null;
  generatedAt: string | null;
  ungroupedPlayerIds: number[];
  rosterDiff: GroupingRosterDiff;
}

export interface GroupingFixedGroupsRequest {
  A: number[];
  B: number[];
}

export interface GroupingGenerateRequest {
  confirm?: boolean;
  strategy?: GroupingStrategy;
  /** 仅 strategy=2 必填：每侧 1–4 个固定组、两侧互不重叠（P-193）。 */
  fixedGroups?: GroupingFixedGroupsRequest;
}

export interface GroupingTeamsRequest {
  A: number[];
  B: number[];
}

/** 每组队长（A/B 各至多一位，null 表示未指定，P-252）。 */
export interface GroupingCaptains {
  A: number | null;
  B: number | null;
}

/** GRP-04 可选队长：A/B 各至多一位，须属于对应队伍；缺省不修改既有队长。 */
export interface GroupingCaptainsRequest {
  A?: number | null;
  B?: number | null;
}

export interface GroupingAdjustRequest {
  teams: GroupingTeamsRequest;
  /** 缺省不修改既有队长；提供时按请求全量替换（null/缺省清除该侧）。 */
  captains?: GroupingCaptainsRequest;
  expectedFingerprint: string;
  confirm?: boolean;
}

export interface GroupingSaveRequest {
  expectedFingerprint: string;
  confirm?: boolean;
}

export interface GroupingSnapshot {
  savedAt: string;
  rosterFingerprint: string;
  teams: GroupingTeams;
  strategy: GroupingStrategy;
  strategyLabel: string;
  fixedGroups?: GroupingFixedGroups | null;
  fills?: FixedGroupFill[] | null;
}

export interface GroupingSaveResponse {
  savedAt: string;
  snapshot: GroupingSnapshot;
}

export interface GroupingClearResult {
  cleared: boolean;
}

export interface GroupingResponse {
  grouping: GroupingAdmin;
}

export function groupingTeamName(
  match: Pick<MatchSummary, 'homeTeamName' | 'awayTeamName'>,
  team: GroupingTeam,
): string {
  return team === 'A' ? match.homeTeamName : match.awayTeamName;
}

export const MATCH_TYPE_TEXT: Readonly<Record<MatchType, string>> = {
  0: '对外比赛',
  1: '队内赛',
  2: '训练赛',
  3: '友谊赛',
};

export const MATCH_STATUS_TEXT: Readonly<Record<MatchStatus, string>> = {
  0: '报名中',
  1: '报名截止',
  2: '已锁定',
  3: '进行中',
  4: '已结束',
  5: '已延期',
  6: '已取消',
};

export function matchTypeText(code: number | null | undefined): string {
  return code === null || code === undefined ? '' : (MATCH_TYPE_TEXT[code as MatchType] ?? '');
}

export function matchStatusText(code: number | null | undefined): string {
  return code === null || code === undefined ? '' : (MATCH_STATUS_TEXT[code as MatchStatus] ?? '');
}

/** P-208 系统自动建赛（周一定时任务）的创建人取值。 */
export const SYSTEM_MATCH_CREATED_BY = 0;

/** 比赛创建方式文案：系统自动建赛（created_by=0）或管理员手动创建。 */
export function matchCreationMethodText(createdBy: number | null | undefined): string {
  if (createdBy === null || createdBy === undefined) {
    return '';
  }
  return createdBy === SYSTEM_MATCH_CREATED_BY ? '系统自动' : '管理员手动';
}

/** 赛程场次派生的最小字段集。 */
export type SeasonMatch = Pick<MatchSummary, 'season' | 'seasonMatchNo' | 'totalMatchNo'>;

/** 赛程场次文案：2026赛季第5场（累计5场）；比赛缺失时返回空串。 */
export function seasonMatchText(match: SeasonMatch | null | undefined): string {
  if (!match) {
    return '';
  }
  return `${match.season}赛季第${match.seasonMatchNo}场（累计${match.totalMatchNo}场）`;
}

/** 比分字段组合；比分缺失（null/undefined）时视为未知。 */
export interface MatchScore {
  scoreHome?: number | null;
  scoreAway?: number | null;
}

/** 比分值：1 : 0；比分缺失时返回 VS。 */
export function matchScoreValue(match: MatchScore): string {
  if (match.scoreHome == null || match.scoreAway == null) {
    return 'VS';
  }
  return `${match.scoreHome} : ${match.scoreAway}`;
}

/** 对阵比分文案：橙队 1 : 0 兰队；比分缺失时降级为主队 VS 客队。 */
export function matchScoreLine(
  match: MatchScore & { homeTeamName: string; awayTeamName: string },
): string {
  const home = match.homeTeamName || '主队';
  const away = match.awayTeamName || '客队';
  if (match.scoreHome == null || match.scoreAway == null) {
    return `${home} VS ${away}`;
  }
  return `${home} ${match.scoreHome} : ${match.scoreAway} ${away}`;
}

const MIN_MATCH_DURATION_MS = 2 * 60 * 60 * 1000;
const MAX_MATCH_DURATION_MS = 4 * 60 * 60 * 1000;
const CANCEL_LOCK_SECONDS = 1 * 60 * 60;

/** MAT-04/05/07/11：开始/结束相差 2–4 小时，开赛晚于当天 01:00（Asia/Shanghai）。 */
export function matchScheduleError(
  startAt: string | null | undefined,
  endAt: string | null | undefined,
): string | null {
  if (!startAt || !endAt) {
    return '请选择开始与结束时间';
  }
  const start = Date.parse(startAt);
  const end = Date.parse(endAt);
  if (Number.isNaN(start) || Number.isNaN(end)) {
    return '时间格式不正确';
  }
  const duration = end - start;
  if (duration < MIN_MATCH_DURATION_MS || duration > MAX_MATCH_DURATION_MS) {
    return '开始/结束时间相差必须为 2–4 小时';
  }
  const local = new Date(start + SHANGHAI_OFFSET_MS);
  const seconds = local.getUTCHours() * 3600 + local.getUTCMinutes() * 60 + local.getUTCSeconds();
  return seconds <= CANCEL_LOCK_SECONDS ? '开赛时间必须晚于当天 01:00' : null;
}

export interface MatchDerivedDeadlines {
  signupDeadline: string;
  cancelLock: string;
}

/** 按系统设置推导「开赛前一天 HH:mm」（Asia/Shanghai）的报名截止/锁定 ISO 时刻；入参非法返回 null。 */
export function deriveMatchDeadlines(
  startAt: string | null | undefined,
  signupDeadlineTime: string,
  cancelLockTime: string,
): MatchDerivedDeadlines | null {
  if (!startAt) {
    return null;
  }
  const start = Date.parse(startAt);
  if (Number.isNaN(start)) {
    return null;
  }
  if (!isValidSettingsTime(signupDeadlineTime) || !isValidSettingsTime(cancelLockTime)) {
    return null;
  }
  const shanghai = new Date(start + SHANGHAI_OFFSET_MS);
  const year = shanghai.getUTCFullYear();
  const month = shanghai.getUTCMonth();
  const day = shanghai.getUTCDate() - 1;
  const toInstant = (time: string): string => {
    const hour = Number(time.slice(0, 2));
    const minute = Number(time.slice(3, 5));
    return new Date(Date.UTC(year, month, day, hour, minute) - SHANGHAI_OFFSET_MS).toISOString();
  };
  return {
    signupDeadline: toInstant(signupDeadlineTime),
    cancelLock: toInstant(cancelLockTime),
  };
}

/** 单场报名截止/锁定校验：截止不得晚于锁定，锁定必须早于开赛。 */
export function matchDeadlineError(
  startAt: string | null | undefined,
  signupDeadline: string | null | undefined,
  cancelLock: string | null | undefined,
): string | null {
  if (!startAt || !signupDeadline || !cancelLock) {
    return '请选择报名截止时间与报名锁定时间';
  }
  const start = Date.parse(startAt);
  const deadline = Date.parse(signupDeadline);
  const lock = Date.parse(cancelLock);
  if ([start, deadline, lock].some((value) => Number.isNaN(value))) {
    return '时间格式不正确';
  }
  if (deadline > lock) {
    return '报名截止时间不能晚于报名锁定时间';
  }
  if (lock >= start) {
    return '报名锁定时间必须早于开赛时间';
  }
  return null;
}

export interface MatchCapacitySnapshot {
  capacity: number;
  guestCapacity: number;
  confirmedCount: number;
  guestCount: number;
}

/** 正式/外挂名额分别不得低于对应已确认人数。 */
export function matchCapacityError(input: MatchCapacitySnapshot): string | null {
  if (input.capacity < input.confirmedCount) {
    return '正式名额不得低于已确认正式人数';
  }
  if (input.guestCapacity < input.guestCount) {
    return '外挂名额不得低于已确认外挂人数';
  }
  return null;
}

export function matchPostponable(status: number | null | undefined): boolean {
  return status === 0 || status === 1 || status === 2 || status === 3;
}

export function matchReschedulable(status: number | null | undefined): boolean {
  return status === MATCH_STATUS_POSTPONED;
}

/** 终态不可取消；已延期可取消。 */
export function matchCancellable(status: number | null | undefined): boolean {
  return (
    status === 0 ||
    status === 1 ||
    status === 2 ||
    status === 3 ||
    status === MATCH_STATUS_POSTPONED
  );
}

/** 管理员补录报名仅对未开赛的报名中/报名截止/锁定（0–2）开放。 */
export function matchRegistrationAddable(status: number | null | undefined): boolean {
  return status === 0 || status === 1 || status === MATCH_STATUS_LOCKED;
}

/** 自动/手动切换仅对普通状态 0–4 开放；已延期与已取消由专用流程管理。 */
export function matchManualToggleable(status: number | null | undefined): boolean {
  return (
    status === 0 ||
    status === 1 ||
    status === 2 ||
    status === 3 ||
    status === MATCH_STATUS_FINISHED
  );
}

export interface MatchStatusCommandOption {
  status: MatchStatus;
  label: string;
  disabled: boolean;
  reason: string;
}

const MATCH_STATUSES: MatchStatus[] = [0, 1, 2, 3, 4, 5, 6];

/**
 * B02 状态下拉：列出全部 7 个状态，按后端合法集（MAT-06/07/08）禁用并给出原因。
 * 0–4 恒可（含从终态恢复）；5 仅源状态 0–3 且有 `match:edit:any`；
 * 6 在已结束/已取消时禁用。
 */
export function matchStatusCommandOptions(input: {
  currentStatus: number;
  canEditAny: boolean;
  canChangeStatus: boolean;
}): MatchStatusCommandOption[] {
  return MATCH_STATUSES.map((status) => {
    const label = MATCH_STATUS_TEXT[status];
    if (status === MATCH_STATUS_POSTPONED) {
      if (!input.canEditAny) {
        return { status, label, disabled: true, reason: '需要编辑比赛权限' };
      }
      if (!matchPostponable(input.currentStatus)) {
        return { status, label, disabled: true, reason: '当前状态不可延期' };
      }
      return { status, label, disabled: false, reason: '' };
    }
    if (!input.canChangeStatus) {
      return { status, label, disabled: true, reason: '需要状态管理权限' };
    }
    if (status === MATCH_STATUS_CANCELLED && !matchCancellable(input.currentStatus)) {
      return { status, label, disabled: true, reason: '当前状态不可取消' };
    }
    return { status, label, disabled: false, reason: '' };
  });
}

export function matchSeasonError(season: string | null | undefined): string | null {
  if (!season) {
    return null;
  }
  return /^\d{4}$/.test(season) ? null : '赛季必须为四位年份';
}

/** 编辑比赛时赛季不可清空（创建允许留空默认当前年份）。 */
export function matchSeasonEditError(season: string | null | undefined): string | null {
  if (!season || !season.trim()) {
    return '请输入赛季';
  }
  return matchSeasonError(season.trim());
}

export function matchScorePairError(
  scoreHome: number | null | undefined,
  scoreAway: number | null | undefined,
): string | null {
  const hasHome = scoreHome !== null && scoreHome !== undefined;
  const hasAway = scoreAway !== null && scoreAway !== undefined;
  return hasHome === hasAway ? null : '比分必须成对填写';
}

/** 跨端统一的比赛状态展示语气，对应各端状态标签的颜色修饰类。 */
export type MatchStatusTone =
  | 'open'
  | 'closed'
  | 'locked'
  | 'live'
  | 'finished'
  | 'postponed'
  | 'cancelled';

/** 与原型 prototype/assets/css/style.css 的状态徽标一一对应。 */
export function matchStatusTone(
  status: MatchStatus | null | undefined,
): MatchStatusTone {
  switch (status) {
    case 0:
      return 'open';
    case 1:
      return 'closed';
    case 2:
      return 'locked';
    case 3:
      return 'live';
    case 4:
      return 'finished';
    case 5:
      return 'postponed';
    case 6:
      return 'cancelled';
    default:
      return 'closed';
  }
}

export const EVENT_TYPE_TEXT: Readonly<Record<EventType, string>> = {
  0: '进球',
  1: '乌龙球',
  2: '换人',
  3: '黄牌',
  4: '红牌',
};

export const EVENT_HALF_TEXT: Readonly<Record<EventHalf, string>> = {
  0: '上半场',
  1: '下半场',
};

export function eventTypeText(code: number | null | undefined): string {
  return code === null || code === undefined ? '' : (EVENT_TYPE_TEXT[code as EventType] ?? '');
}

export function eventHalfText(code: number | null | undefined): string {
  return code === null || code === undefined ? '' : (EVENT_HALF_TEXT[code as EventHalf] ?? '');
}

/** 事件录入仅进行中/已结束。 */
export function eventEntryOpen(status: number | null | undefined): boolean {
  return status === MATCH_STATUS_IN_PROGRESS || status === MATCH_STATUS_FINISHED;
}

const EVENT_EDIT_WINDOW_MS = 24 * 60 * 60 * 1000;

/** 球员赛后 24 小时编辑窗口；管理员不受限。仅用于按钮启用说明，服务端强校验。 */
export function eventEditWindowOpen(endAt: string, now: number = Date.now()): boolean {
  const end = Date.parse(endAt);
  return !Number.isNaN(end) && now <= end + EVENT_EDIT_WINDOW_MS;
}

export const POSITION_TEXT: Readonly<Record<number, string>> = {
  0: '门将',
  1: '后卫',
  2: '中场',
  3: '前锋',
};

export function positionText(code: number | null | undefined): string {
  return code === null || code === undefined ? '—' : (POSITION_TEXT[code] ?? '—');
}

export const REGISTRATION_STATUS = {
  CONFIRMED: 0,
  WAITLISTED: 1,
  CANCELLED: 2,
  REMOVED: 3,
} as const;

export const REGISTRATION_STATUS_TEXT: Readonly<Record<number, string>> = {
  0: '已确认',
  1: '候补中',
  2: '已取消',
  3: '已移除',
};

export const ATTENDANCE_STATUS_TEXT: Readonly<Record<number, string>> = {
  0: '正常',
  1: '缺勤',
  2: '临时到场',
};

export const ATTENDANCE_SOURCE_TEXT: Readonly<Record<number, string>> = {
  0: '自助签到',
  1: '管理员',
  2: '系统',
};

/** 考勤来源「管理员后台标记」编码，对应 ATTENDANCE_SOURCE_TEXT 键 1。 */
export const ATTENDANCE_SOURCE_ADMIN = 1;

/** 考勤状态编码：正常 / 缺勤，对应 ATTENDANCE_STATUS_TEXT 键 0 / 1。 */
export const ATTENDANCE_STATUS_PRESENT = 0;
export const ATTENDANCE_STATUS_ABSENT = 1;

/** 正常考勤由管理员标记时的来源文案。 */
export const ATTENDANCE_ADMIN_SOURCE_TEXT = '管理员后台辅助签到';

/** 缺勤考勤由管理员标记时的来源文案。 */
export const ATTENDANCE_ADMIN_ABSENT_SOURCE_TEXT = '管理员后台辅助登记';

/** 考勤来源文案：正常/缺勤且由管理员标记时使用专属文案，其余沿用 ATTENDANCE_SOURCE_TEXT。 */
export function attendanceSourceText(status: number, source: number): string {
  if (source === ATTENDANCE_SOURCE_ADMIN) {
    if (status === ATTENDANCE_STATUS_PRESENT) {
      return ATTENDANCE_ADMIN_SOURCE_TEXT;
    }
    if (status === ATTENDANCE_STATUS_ABSENT) {
      return ATTENDANCE_ADMIN_ABSENT_SOURCE_TEXT;
    }
  }
  return ATTENDANCE_SOURCE_TEXT[source] ?? '';
}


/** MAT-12 请求体：延期需 startAt/endAt，取消需 reason。 */
export interface MatchStatusUpdate {
  status: MatchStatus;
  version: number;
  manualStatus?: boolean;
  reason?: string;
  startAt?: string;
  endAt?: string;
}

/** REG-02 响应：取消 CONFIRMED 时返回真实递补结果。 */
export interface CancellationResult extends PromotionResult {
  cancelled: boolean;
}

/** 新建比赛表单的报名名额默认值；与 SET-01 缺失键的回退口径一致。 */
export interface CapacityDefaults {
  capacity: number;
  guestCapacity: number;
  waitlistCapacity: number;
}

export const DEFAULT_CAPACITY_DEFAULTS: CapacityDefaults = {
  capacity: 30,
  guestCapacity: 4,
  waitlistCapacity: 2,
};

export function capacityDefaults(
  settings?: { maxPlayers: number; maxGuests: number; maxWaitlist: number } | null,
): CapacityDefaults {
  if (!settings) {
    return { ...DEFAULT_CAPACITY_DEFAULTS };
  }
  return {
    capacity: settings.maxPlayers,
    guestCapacity: settings.maxGuests,
    waitlistCapacity: settings.maxWaitlist,
  };
}

export type CheckInWindowState = 'open' | 'before' | 'after';

const SHANGHAI_OFFSET_MS = 8 * 60 * 60 * 1000;
const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * 签到窗口：比赛当天 00:00 起且不早于报名截止与锁定时间，至当天 23:59（Asia/Shanghai）。
 * 仅用于按钮启用与禁用说明；服务端仍按同一规则强校验。
 */
export function checkInWindowState(
  match: Pick<MatchDetail, 'startAt' | 'signupDeadline' | 'cancelLock'>,
  now: number = Date.now(),
): CheckInWindowState {
  const start = Date.parse(match.startAt);
  if (Number.isNaN(start)) {
    return 'after';
  }
  // Asia/Shanghai 固定 UTC+8：比赛当天开始 = 当天 00:00（本地）。
  const localDayStart =
    Math.floor((start + SHANGHAI_OFFSET_MS) / DAY_MS) * DAY_MS - SHANGHAI_OFFSET_MS;
  const opensAt = Math.max(
    localDayStart,
    parseOrAbsent(match.signupDeadline),
    parseOrAbsent(match.cancelLock),
  );
  if (now < opensAt) {
    return 'before';
  }
  return now < localDayStart + DAY_MS ? 'open' : 'after';
}

function parseOrAbsent(value: string | null | undefined): number {
  const parsed = value ? Date.parse(value) : Number.NaN;
  return Number.isNaN(parsed) ? Number.NEGATIVE_INFINITY : parsed;
}
