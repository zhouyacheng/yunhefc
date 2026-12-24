// C 端 typed client：页面所有请求的唯一入口（认证握手见下方认证段）。
// 页面只表达意图；路径、分页、幂等键与 CSRF 留在实现内。错误按 ApiError 原样抛出，
// 页面各自保留提示文案与冲突刷新语义。
import type {
  ActivityDetail,
  ActivitySignup,
  ActivityStatus,
  ActivitySummary,
  ActivityType,
  AlbumDeleteResult,
  AlbumDetail,
  AlbumPhoto,
  AlbumPhotoDeleteResult,
  AlbumPhotoUpload,
  AlbumSummary,
  AppVersionView,
  Attendance,
  AttendanceRow,
  AuthUser,
  AvatarUploadView,
  BindPhonePayload,
  CancellationResult,
  ContentPost,
  CooperationView,
  EventCreate,
  EventTimeline,
  EventUpdate,
  FixedGroupPublic,
  HomeMenuVisibility,
  HomeMenusResponse,
  GroupingView,
  InviteAcceptResult,
  InviteCreated,
  InviteLanding,
  Leaderboard,
  LeaderboardScope,
  LedgerCategory,
  LedgerDailyTotal,
  LedgerEntry,
  LedgerPeriod,
  LedgerStatistics,
  LedgerSummary,
  LedgerType,
  LineupView,
  MatchDetail,
  MatchEvent,
  MatchStatusUpdate,
  MatchSummary,
  MessagePublicList,
  MiniLoginResult,
  MyMatchRegistration,
  MyRegistration,
  Notification,
  NotificationReadAllResult,
  NotificationReadResult,
  NotificationUnreadCount,
  Page,
  PlayerProfileUpdate,
  PlayerMatchesView,
  PlayerPublic,
  PlayerView,
  PostLikeResult,
  Registration,
  RegistrationRow,
  SponsorPublicList,
  TeamDashboard,
  TeamStats,
  VoteDetail,
  VoteStatus,
  VoteSummary,
} from '../types/api';
import { HOME_MENU_KEYS } from '../types/api';
import { errorMessage } from './api-errors';
import type { ContentReportTargetType } from './content';
import { newIdempotencyKey } from './idempotency';
import type { InvitePayload } from './invite';
import { ensureCsrf, request, uploadFile, type RequestOptions } from './request';
import { DEFAULT_PAGE_SIZE, filterQueryString, type ScheduleFilters } from './match-query';

const ROSTER_PAGE_SIZE = 100;

type QueryValue = string | number | undefined;

function queryString(query: Record<string, QueryValue>): string {
  const parts = Object.entries(query)
    .filter(([, value]) => value !== undefined && value !== '')
    .map(([key, value]) => `${key}=${encodeURIComponent(String(value))}`);
  return parts.length ? `?${parts.join('&')}` : '';
}

/** 布尔参数在 query string 里只能写成字符串。 */
function flag(enabled: boolean | undefined): 'true' | undefined {
  return enabled ? 'true' : undefined;
}

/** 高风险写接口：CSRF + 每次操作新幂等键。 */
async function highRiskWrite<T>(
  method: 'POST' | 'PATCH' | 'DELETE',
  path: string,
  body?: unknown,
): Promise<T> {
  await ensureCsrf();
  return request<T>(method, path, body, { idempotencyKey: newIdempotencyKey() });
}

/** 普通写接口：只需 CSRF，不占用幂等键。 */
async function plainWrite<T>(
  method: 'POST' | 'PUT' | 'PATCH' | 'DELETE',
  path: string,
  body?: unknown,
  options?: RequestOptions,
): Promise<T> {
  await ensureCsrf();
  return options ? request<T>(method, path, body, options) : request<T>(method, path, body);
}

async function fetchAllPages<T>(path: string, query: Record<string, QueryValue>): Promise<T[]> {
  const first = await request<Page<T>>(
    'GET',
    `${path}${queryString({ ...query, page: 1, pageSize: ROSTER_PAGE_SIZE })}`,
  );
  const items = [...first.items];
  for (let page = 2; page <= first.totalPages; page += 1) {
    const next = await request<Page<T>>(
      'GET',
      `${path}${queryString({ ...query, page, pageSize: ROSTER_PAGE_SIZE })}`,
    );
    items.push(...next.items);
  }
  return items;
}

// ---- 认证（会话编排在 session.ts，这里只负责端点） ----

export interface MeView {
  user: AuthUser;
  player?: PlayerView | null;
  permissions?: string[] | null;
}

/** AUTH-04 / AUTH-21 共用：登录或绑定成功后的会话结果。 */
export interface SessionResult extends MeView {
  csrfToken: string;
}

/** AUTH-10 当前身份。 */
export function fetchMe(): Promise<MeView> {
  return request<MeView>('GET', '/me');
}

/** AUTH-04 手机号+密码登录；与 Web 共用，CSRF 由 ensureCsrf 按需获取。 */
export function passwordLogin(phone: string, password: string): Promise<SessionResult> {
  return plainWrite<SessionResult>(
    'POST',
    '/auth/login',
    { phone, password },
    // 凭证错误的 401 不清掉已有会话。
    { skipSessionResetOn401: true },
  );
}

/** AUTH-20 小程序登录；免 CSRF，登录前不预取 token。 */
export function miniLogin(code: string): Promise<MiniLoginResult> {
  return request<MiniLoginResult>('POST', '/auth/mini/login', { code });
}

/** AUTH-21 绑定手机号；免 CSRF，凭一次性 bindTicket。 */
export function bindPhoneWithTicket(
  bindTicket: string,
  payload: BindPhonePayload,
): Promise<SessionResult> {
  return request<SessionResult>('POST', '/auth/mini/bind-phone', { bindTicket, ...payload });
}

/** AUTH-05 退出登录。 */
export function logoutRequest(): Promise<void> {
  return plainWrite<void>('POST', '/auth/logout');
}

/** AUTH-02 绑定手机号短信验证码。 */
export function sendBindSmsCode(phone: string): Promise<void> {
  return plainWrite<void>('POST', '/auth/sms-codes', { phone, purpose: 'BIND' });
}

export interface AdminTicketView {
  ticket: string;
  expiresIn: number;
}

/** AUTH-18 C→B 交接票据；60 秒内一次性兑换，无后台权限返回 40301。 */
export function issueAdminTicket(): Promise<AdminTicketView> {
  return plainWrite<AdminTicketView>('POST', '/auth/admin-ticket');
}

// ---- 邀请 ----

/** INV-01 邀请落地；公开可读。 */
export function fetchInvite(token: string): Promise<InviteLanding> {
  return request<InviteLanding>('GET', `/invites/${encodeURIComponent(token)}`);
}

/** INV-02 接受邀请；比赛邀请只返回 matchId，不自动报名。 */
export function acceptInvite(token: string): Promise<InviteAcceptResult> {
  return plainWrite<InviteAcceptResult>('POST', `/invites/${encodeURIComponent(token)}/accept`);
}

/** INV-03 创建比赛邀请；token 只返回一次。 */
export function createMatchInvite(matchId: number, payload: InvitePayload): Promise<InviteCreated> {
  return highRiskWrite<InviteCreated>('POST', `/matches/${matchId}/invites`, payload);
}

/** INV-07 创建活动邀请；token 只返回一次。 */
export function createActivityInvite(
  activityId: number,
  payload: InvitePayload,
): Promise<InviteCreated> {
  return highRiskWrite<InviteCreated>('POST', `/activities/${activityId}/invites`, payload);
}

// ---- 比赛 ----

export interface MatchListQuery {
  /** 已归一的筛选；编码口径由 match-query 统一维护。 */
  filters?: ScheduleFilters;
  page?: number;
  pageSize?: number;
}

/** MAT-02 C 端列表：固定 scope=all + 开赛倒序，筛选串追加在分页之后。 */
export function listMatches(query: MatchListQuery = {}): Promise<Page<MatchSummary>> {
  const page = Math.max(1, Math.floor(query.page ?? 1) || 1);
  const pageSize = query.pageSize ?? DEFAULT_PAGE_SIZE;
  const filters = query.filters ? filterQueryString(query.filters) : '';
  const suffix = filters ? `&${filters}` : '';
  return request<Page<MatchSummary>>(
    'GET',
    `/matches?scope=all&sort=startAt:desc&page=${page}&pageSize=${pageSize}${suffix}`,
  );
}

/** MAT-02 首页取数：不限状态按开赛时间倒序取前 4 场，Hero 为第 1 条。 */
export function listRecentMatches(limit = 4): Promise<Page<MatchSummary>> {
  return request<Page<MatchSummary>>('GET', `/matches?sort=startAt:desc&pageSize=${limit}`);
}

/** MAT-14 C 端赛季选项。 */
export async function listMatchSeasons(): Promise<string[]> {
  const { items } = await request<{ items: string[] }>('GET', '/matches/seasons');
  return items || [];
}

export function fetchMatchDetail(id: number): Promise<MatchDetail> {
  return request<MatchDetail>('GET', `/matches/${id}`);
}

// ---- 报名与考勤 ----

export interface MyRegistrationQuery {
  scope: 'active' | 'history';
  page: number;
  pageSize: number;
}

/** REG-03 我的报名（active/history）。 */
export function listMyRegistrations(query: MyRegistrationQuery): Promise<Page<MyRegistration>> {
  const { scope, page, pageSize } = query;
  return request<Page<MyRegistration>>(
    'GET',
    `/me/registrations${queryString({ scope, page, pageSize })}`,
  );
}

export function fetchMyMatchRegistration(id: number): Promise<MyMatchRegistration> {
  return request<MyMatchRegistration>('GET', `/matches/${id}/registrations/me`);
}

export interface FullRoster {
  confirmed: RegistrationRow[];
  waitlist: RegistrationRow[];
  attendance: AttendanceRow[];
  attendanceError: string;
}

/** REG-05 status=0/1 + ATT-03 全部页；考勤失败不阻断名单。 */
export async function fetchFullRoster(id: number): Promise<FullRoster> {
  const attendancePromise = fetchAllPages<AttendanceRow>(`/matches/${id}/attendance`, {}).then(
    (items) => ({ items, error: '' }),
    (error: unknown) => ({
      items: [] as AttendanceRow[],
      error: errorMessage(error, '考勤加载失败，名单未显示考勤'),
    }),
  );
  const [confirmed, waitlist, attendance] = await Promise.all([
    fetchAllPages<RegistrationRow>(`/matches/${id}/registrations`, { status: 0 }),
    fetchAllPages<RegistrationRow>(`/matches/${id}/registrations`, { status: 1 }),
    attendancePromise,
  ]);
  return {
    confirmed,
    waitlist,
    attendance: attendance.items,
    attendanceError: attendance.error,
  };
}

export async function signupMatch(id: number): Promise<Registration> {
  const result = await highRiskWrite<{ registration: Registration }>(
    'POST',
    `/matches/${id}/registrations`,
  );
  return result.registration;
}

export function cancelMyRegistration(id: number): Promise<CancellationResult> {
  return highRiskWrite<CancellationResult>('DELETE', `/matches/${id}/registrations/me`);
}

export async function checkInMatch(id: number): Promise<Attendance> {
  const result = await highRiskWrite<{ attendance: Attendance }>('POST', `/matches/${id}/check-in`);
  return result.attendance;
}

// ---- 比赛状态与事件 ----

export function changeMatchStatus(id: number, body: MatchStatusUpdate): Promise<void> {
  return highRiskWrite<void>('POST', `/matches/${id}/status`, body);
}

export function fetchEvents(id: number): Promise<EventTimeline> {
  return request<EventTimeline>('GET', `/matches/${id}/events`);
}

export async function createMatchEvent(id: number, payload: EventCreate): Promise<MatchEvent> {
  const result = await highRiskWrite<{ event: MatchEvent }>(
    'POST',
    `/matches/${id}/events`,
    payload,
  );
  return result.event;
}

export function updateMatchEvent(eventId: number, payload: EventUpdate): Promise<void> {
  return highRiskWrite<void>('PATCH', `/events/${eventId}`, payload);
}

export function deleteMatchEvent(eventId: number, version: number): Promise<void> {
  return highRiskWrite<void>('DELETE', `/events/${eventId}`, { version });
}

// ---- 阵容与分组 ----

export function fetchLineup(id: number, side: number): Promise<LineupView> {
  return request<LineupView>('GET', `/matches/${id}/lineups/${side}`);
}

export function fetchGrouping(id: number): Promise<GroupingView> {
  return request<GroupingView>('GET', `/matches/${id}/grouping`);
}

// ---- 通知 ----

export interface NotificationQuery {
  page: number;
  pageSize: number;
  unread?: boolean;
}

/** NTF-01 通知分页；unread=true 仅未读。 */
export function listNotifications(query: NotificationQuery): Promise<Page<Notification>> {
  return request<Page<Notification>>(
    'GET',
    `/notifications${queryString({
      page: query.page,
      pageSize: query.pageSize,
      unread: flag(query.unread),
    })}`,
  );
}

/** NTF-02 未读角标。 */
export async function fetchUnreadNotificationCount(): Promise<number> {
  const { count } = await request<NotificationUnreadCount>('GET', '/notifications/unread-count');
  return count;
}

export function markNotificationRead(id: number): Promise<NotificationReadResult> {
  return plainWrite<NotificationReadResult>('POST', `/notifications/${id}/read`);
}

export function markAllNotificationsRead(): Promise<NotificationReadAllResult> {
  return plainWrite<NotificationReadAllResult>('POST', '/notifications/read-all');
}

// ---- 我的资料 ----

export function saveMyPlayer(payload: PlayerProfileUpdate): Promise<PlayerView> {
  return plainWrite<PlayerView>('PATCH', '/me/player', payload);
}

/** FIL-01：上传只返回 objectKey/signedUrl，绑定仍走 saveMyPlayer。 */
export async function uploadAvatar(filePath: string): Promise<AvatarUploadView> {
  await ensureCsrf();
  return uploadFile<AvatarUploadView>('/files/avatar', filePath);
}

// ---- 球队 ----

export interface TeamPlayersQuery {
  all?: boolean;
  season?: string;
}

/** PLR-01 位置分组预览；all=true 返回各组全部。 */
export async function listTeamPlayers(query: TeamPlayersQuery = {}): Promise<PlayerPublic[]> {
  const { items } = await request<{ items: PlayerPublic[] }>(
    'GET',
    `/team/players${queryString({ all: flag(query.all), season: query.season })}`,
  );
  return items || [];
}

/** STA-01 赛季统计；缺省当前年份。 */
export function fetchTeamStats(season?: string): Promise<TeamStats> {
  return request<TeamStats>('GET', `/team/stats${queryString({ season })}`);
}

/** DBD-01 球队看板：数据缓存 10 分钟，仅持 dashboard:view:any 的账号可读。 */
export function fetchTeamDashboard(): Promise<TeamDashboard> {
  return request<TeamDashboard>('GET', '/team/dashboard');
}

/** COOP-01 相互配合（助攻）公开只读。 */
export function fetchCooperation(): Promise<CooperationView> {
  return request<CooperationView>('GET', '/team/cooperation');
}

/** PLR-10 球员个人比赛数据；season 缺省由服务端取当前上海年份。 */
export function fetchPlayerMatches(
  playerId: number,
  season?: string,
): Promise<PlayerMatchesView> {
  return request<PlayerMatchesView>(
    'GET',
    `/team/players/${playerId}/matches${queryString({ season })}`,
  );
}

export interface LeaderboardsQuery {
  season?: string;
  scope?: LeaderboardScope;
}

/** STA-03 排行榜；生涯累计忽略并省略 season。 */
export function fetchLeaderboards(query: LeaderboardsQuery = {}): Promise<Leaderboard> {
  const season = query.scope === 'all' ? undefined : query.season;
  return request<Leaderboard>(
    'GET',
    `/team/leaderboards${queryString({ season, scope: query.scope })}`,
  );
}

// ---- 队内活动 ----

/** 最近活动（所有报名中活动）/已结束活动（含已取消）/历史/全部；缺省由服务端按 all 处理。 */
export type ActivityScope = 'latest' | 'finished' | 'history' | 'all';

export interface ActivityListQuery {
  type?: ActivityType;
  status?: ActivityStatus;
  scope?: ActivityScope;
  month?: string;
  startDate?: string;
  endDate?: string;
  page?: number;
  pageSize?: number;
}

/** ACT-01 C 端活动列表；登录时含 mySignup。「最近活动」为所有报名中活动，正常分页。 */
export function listActivities(query: ActivityListQuery = {}): Promise<Page<ActivitySummary>> {
  const filters = queryString({
    type: query.type,
    status: query.status,
    scope: query.scope,
    month: query.month,
    startDate: query.startDate,
    endDate: query.endDate,
  });
  const page = Math.max(1, Math.floor(query.page ?? 1) || 1);
  const pageSize = query.pageSize ?? DEFAULT_PAGE_SIZE;
  return request<Page<ActivitySummary>>(
    'GET',
    `/activities${filters}${filters ? '&' : '?'}page=${page}&pageSize=${pageSize}`,
  );
}

/** ACT-02 活动详情；不内联报名名单，报名队列另调 ACT-05。 */
export function fetchActivity(id: number): Promise<ActivityDetail> {
  return request<ActivityDetail>('GET', `/activities/${id}`);
}

export interface ActivitySignupPayload {
  withFamily: boolean;
  familyNote?: string;
}

/** ACT-03 报名；满员与状态冲突由服务端返回 40918/40917。 */
export async function signupActivity(
  id: number,
  payload: ActivitySignupPayload,
): Promise<ActivitySignup> {
  const result = await highRiskWrite<{ signup: ActivitySignup }>(
    'POST',
    `/activities/${id}/signups`,
    payload,
  );
  return result.signup;
}

/** ACT-04 取消本人报名；重复取消返回 cancelled=false。 */
export function cancelActivitySignup(id: number): Promise<{ cancelled: boolean }> {
  return highRiskWrite<{ cancelled: boolean }>('DELETE', `/activities/${id}/signups/me`);
}

/** ACT-16 活动分享留痕；仅已登录用户调用，每次触发写一条审计（P-249）。 */
export function recordActivityShare(id: number): Promise<{ shared: boolean }> {
  return plainWrite<{ shared: boolean }>('POST', `/activities/${id}/share`);
}

export interface ActivityStatusUpdate {
  status: ActivityStatus;
  version: number;
  reason?: string;
}

/** ACT-13 C 端详情流转状态；仅 activity:manage:any 可用。 */
export function changeActivityStatus(id: number, body: ActivityStatusUpdate): Promise<void> {
  return highRiskWrite<void>('POST', `/activities/${id}/status`, body);
}

/** ACT-05 报名队列分页；C12/MP11 详情页登录后按 activity:view:any 展示。 */
export function listActivitySignups(
  id: number,
  query: { page: number; pageSize: number },
): Promise<Page<ActivitySignup>> {
  return request<Page<ActivitySignup>>('GET', `/activities/${id}/signups${queryString(query)}`);
}

// ---- 账本（C 端只读） ----

export interface LedgerFilter {
  type?: LedgerType;
  categoryId?: number;
  from?: string;
  to?: string;
  keyword?: string;
}

export interface LedgerEntryQuery extends LedgerFilter {
  page?: number;
  pageSize?: number;
}

/** LED-01 流水列表；from/to 为 ISO-8601 时间。 */
export function listLedgerEntries(query: LedgerEntryQuery = {}): Promise<Page<LedgerEntry>> {
  const page = Math.max(1, Math.floor(query.page ?? 1) || 1);
  const pageSize = query.pageSize ?? DEFAULT_PAGE_SIZE;
  return request<Page<LedgerEntry>>(
    'GET',
    `/ledger/entries${queryString({
      type: query.type,
      categoryId: query.categoryId,
      from: query.from,
      to: query.to,
      keyword: query.keyword,
      page,
      pageSize,
    })}`,
  );
}

/** LED-13 按日小计；筛选口径与 LED-01 一致（含关键字）。 */
export async function listLedgerDailyTotals(
  filter: LedgerFilter = {},
): Promise<LedgerDailyTotal[]> {
  const { items } = await request<{ items: LedgerDailyTotal[] }>(
    'GET',
    `/ledger/daily-totals${queryString({
      type: filter.type,
      categoryId: filter.categoryId,
      from: filter.from,
      to: filter.to,
      keyword: filter.keyword,
    })}`,
  );
  return items || [];
}

export interface LedgerStatisticsQuery {
  period: LedgerPeriod;
  anchor?: string;
  from?: string;
  to?: string;
}

/** LED-14 周期统计；自定义时间用 from/to（YYYY-MM-DD）。 */
export function fetchLedgerStatistics(query: LedgerStatisticsQuery): Promise<LedgerStatistics> {
  return request<LedgerStatistics>(
    'GET',
    `/ledger/statistics${queryString({
      period: query.period,
      anchor: query.anchor,
      from: query.from,
      to: query.to,
    })}`,
  );
}

/** LED-02 汇总；余额 = 收入 − 支出。 */
export function fetchLedgerSummary(filter: LedgerFilter = {}): Promise<LedgerSummary> {
  return request<LedgerSummary>(
    'GET',
    `/ledger/summary${queryString({
      type: filter.type,
      categoryId: filter.categoryId,
      from: filter.from,
      to: filter.to,
    })}`,
  );
}

/** LED-08 启用中的分类；direction=null 的通用分类也会返回。 */
export async function listLedgerCategories(): Promise<LedgerCategory[]> {
  const { items } = await request<{ items: LedgerCategory[] }>('GET', '/ledger/categories');
  return items || [];
}

// ---- 动态与相册（M17，05 §3.18 CNT-01~13） ----

export interface AlbumListQuery {
  matchId?: number;
  activityId?: number;
  page?: number;
  pageSize?: number;
}

export interface CreateAlbumBody {
  title: string;
  matchId?: number | null;
  activityId?: number | null;
}

export interface AlbumUpdateBody {
  title?: string;
  coverPhotoId?: number;
}

/** CNT-01：按创建时间倒序分页，可按比赛/活动过滤。 */
export function listAlbums(query: AlbumListQuery = {}): Promise<Page<AlbumSummary>> {
  const page = Math.max(1, Math.floor(query.page ?? 1) || 1);
  const pageSize = query.pageSize ?? DEFAULT_PAGE_SIZE;
  return request<Page<AlbumSummary>>(
    'GET',
    `/albums${queryString({
      matchId: query.matchId,
      activityId: query.activityId,
      page,
      pageSize,
    })}`,
  );
}

/** CNT-02。 */
export function fetchAlbum(id: number): Promise<AlbumDetail> {
  return request<AlbumDetail>('GET', `/albums/${id}`);
}

/** CNT-03：pageSize 只接受 30/60/100。 */
export function listAlbumPhotos(
  albumId: number,
  page: number,
  pageSize: number,
): Promise<Page<AlbumPhoto>> {
  return request<Page<AlbumPhoto>>(
    'GET',
    `/albums/${albumId}/photos${queryString({ page, pageSize })}`,
  );
}

/** CNT-04。 */
export function createAlbum(body: CreateAlbumBody): Promise<AlbumDetail> {
  return highRiskWrite<AlbumDetail>('POST', '/albums', body);
}

/** CNT-05；只发需要修改的字段。 */
export function updateAlbum(id: number, body: AlbumUpdateBody): Promise<AlbumDetail> {
  return highRiskWrite<AlbumDetail>('PATCH', `/albums/${id}`, body);
}

/** CNT-06。 */
export function deleteAlbum(id: number): Promise<AlbumDeleteResult> {
  return highRiskWrite<AlbumDeleteResult>('DELETE', `/albums/${id}`);
}

/** CNT-07：multipart 单文件；上传按钮防重，不使用幂等键。 */
export async function uploadAlbumPhoto(
  albumId: number,
  filePath: string,
): Promise<AlbumPhotoUpload> {
  await ensureCsrf();
  return uploadFile<AlbumPhotoUpload>(`/albums/${albumId}/photos`, filePath);
}

/** CNT-08。 */
export function deleteAlbumPhoto(
  albumId: number,
  photoId: number,
): Promise<AlbumPhotoDeleteResult> {
  return highRiskWrite<AlbumPhotoDeleteResult>('DELETE', `/albums/${albumId}/photos/${photoId}`);
}

/** CNT-09。 */
export function listPosts(query: {
  albumId?: number;
  page: number;
  pageSize: number;
}): Promise<Page<ContentPost>> {
  return request<Page<ContentPost>>('GET', `/posts${queryString(query)}`);
}

/** CNT-10。 */
export function createPost(body: {
  content: string;
  albumId?: number | null;
}): Promise<ContentPost> {
  return highRiskWrite<ContentPost>('POST', '/posts', body);
}

/** CNT-11。 */
export function deletePost(id: number): Promise<{ deleted: boolean }> {
  return highRiskWrite<{ deleted: boolean }>('DELETE', `/posts/${id}`);
}

/** CNT-12：目标状态幂等，不使用幂等键。 */
export function setPostLike(id: number, liked: boolean): Promise<PostLikeResult> {
  return plainWrite<PostLikeResult>('PUT', `/posts/${id}/like`, { liked });
}

/** CNT-13。 */
export function reportContent(
  targetType: ContentReportTargetType,
  targetId: number,
  reason?: string,
): Promise<{ reported: boolean }> {
  return highRiskWrite<{ reported: boolean }>('POST', '/content-reports', {
    targetType,
    targetId,
    reason: reason ?? null,
  });
}

// ---- 投票（M18，05 §3.19 VOT-01~04） ----

export interface VoteListQuery {
  /** 0-进行中（默认）；1-已结束（含已取消）；2-全部。 */
  scope?: number;
  /** P-178 有效状态：0-进行中、1-已结束（含已过截止）、2-已取消；与 scope 取交集。 */
  status?: VoteStatus;
  /** P-178 按截止时间筛选；month 与 startDate/endDate 互斥。 */
  month?: string;
  startDate?: string;
  endDate?: string;
  page: number;
  pageSize: number;
}

/** VOT-01：进行中按截止升序、其余按创建倒序；附 ballotState 三态。 */
export function listVotes(query: VoteListQuery): Promise<Page<VoteSummary>> {
  return request<Page<VoteSummary>>(
    'GET',
    `/votes${queryString({
      scope: query.scope,
      status: query.status,
      month: query.month,
      startDate: query.startDate,
      endDate: query.endDate,
      page: query.page,
      pageSize: query.pageSize,
    })}`,
  );
}

/** VOT-02：分级可见，只返回票数、占比与本人选择。 */
export function fetchVote(id: number): Promise<VoteDetail> {
  return request<VoteDetail>('GET', `/votes/${id}`);
}

/** VOT-03：目标状态幂等，不用幂等键；整批替换本人行集，写响应即最新详情。 */
export function submitVoteBallot(id: number, optionIds: number[]): Promise<VoteDetail> {
  return plainWrite<VoteDetail>('PUT', `/votes/${id}/ballot`, { optionIds });
}

/** VOT-04：状态幂等，不用幂等键；本人无有效票时幂等返回。 */
export function withdrawVoteBallot(id: number): Promise<{ withdrawn: boolean }> {
  return plainWrite<{ withdrawn: boolean }>('DELETE', `/votes/${id}/ballot`);
}

// ---- 赞助（M19，05 §3.20 SPA-01） ----

/** SPA-01：公开赞助墙，免登录；只返回非空等级分组。 */
export function listSponsors(): Promise<SponsorPublicList> {
  return request<SponsorPublicList>('GET', '/sponsors');
}

// ---- 首页功能菜单（M11，05 §3.12 SET-03） ----
// 键与默认值与 frontend/packages/shared/src/home-menu.ts 保持同值（小程序不依赖 workspace 包）。

/** 默认全部展示；配置缺失或读取失败时兜底。 */
export function allHomeMenusVisible(): HomeMenuVisibility {
  return Object.fromEntries(HOME_MENU_KEYS.map((key) => [key, true])) as HomeMenuVisibility;
}

/** SET-03：公开读取首页菜单显隐，免登录；失败按全部展示兜底。 */
export async function fetchHomeMenus(): Promise<HomeMenuVisibility> {
  try {
    const result = await request<HomeMenusResponse>('GET', '/home/menus');
    return { ...allHomeMenusVisible(), ...result.homeMenus };
  } catch {
    return allHomeMenusVisible();
  }
}

// ---- 小程序最低可用版本（M11，05 §3.12 SET-04） ----

/** SET-04：公开读取最低可用版本，免登录；空字符串表示不限制。 */
export function fetchAppVersion(): Promise<AppVersionView> {
  return request<AppVersionView>('GET', '/app/version');
}

// ---- 公共消息（M22，05 §3.23 MSC-01） ----

/** MSC-01：仅登录可读，返回已发布最多 10 条。 */
export function listHomeMessages(): Promise<MessagePublicList> {
  return request<MessagePublicList>('GET', '/messages');
}

// ---- 季度固定小组（M20，05 §3.21 FGR-01） ----

/** FGR-01：当前已公示周期；无已公示时 quarter=null、groups/pool 为空。 */
export function fetchCurrentFixedGroups(): Promise<FixedGroupPublic> {
  return request<FixedGroupPublic>('GET', '/fixed-groups/current');
}
