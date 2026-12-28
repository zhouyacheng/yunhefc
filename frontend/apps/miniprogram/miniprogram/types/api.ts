export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  pageSize: number;
  totalPages: number;
}

export interface AuthUser {
  id: number;
  name: string;
  phoneMasked: string;
  status: number;
  statusLabel: string;
  roles: string[];
  createdAt: string;
  wechatBound: boolean;
}

export interface PlayerView {
  id: number;
  name: string;
  jersey: number | null;
  type: number;
  typeLabel: string;
  position: number;
  positionLabel: string;
  secondaryPosition?: number | null;
  secondaryPositionLabel?: string | null;
  thirdPosition?: number | null;
  thirdPositionLabel?: string | null;
  region?: string | null;
  remark?: string | null;
  skill: number;
  avatarUrl: string | null;
}

/** PLR-03 自助编辑资料；avatarUrl 只接受 FIL-01 返回的 objectKey。 */
export interface PlayerProfileUpdate {
  name: string;
  region: string;
  remark?: string;
  position: number;
  secondaryPosition: number | null;
  thirdPosition: number | null;
  avatarUrl?: string;
}

/** AUTH-21 绑定手机号：已有账号忽略 name/position，新账号必填。 */
export interface BindPhonePayload {
  phone: string;
  code: string;
  name: string;
  position: number;
}

export interface MiniLoginResult {
  needBindPhone: boolean;
  bindTicket: string | null;
  user: AuthUser | null;
  player: PlayerView | null;
  permissions: string[] | null;
  csrfToken: string | null;
}

export interface InviteMatchSummary {
  id: number;
  title: string;
  season: string;
  seasonMatchNo: number;
  totalMatchNo: number;
  startAt: string;
  endAt: string;
  venue: string;
  status: number;
  homeTeamName: string;
  awayTeamName: string;
}

export interface InviteTeamRef {
  id: number;
  name: string;
  shortName: string;
}

export interface InviteInviter {
  id: number;
  name: string;
}

/** INV-01 活动邀请关联活动摘要；活动软删除后仍返回展示摘要。 */
export interface InviteActivitySummary {
  id: number;
  title: string;
  type: ActivityType;
  typeLabel?: string;
  startAt: string;
  endAt: string | null;
  signupDeadline: string;
  capacity: number;
  signupCount: number;
  location: string;
  status: ActivityStatus;
  statusLabel?: string;
}

/** INV-01 邀请落地；列表不返回 token。 */
export interface InviteLanding {
  id: number;
  type: number;
  typeLabel?: string;
  team: InviteTeamRef | null;
  matchId: number | null;
  match: InviteMatchSummary | null;
  activityId: number | null;
  activity: InviteActivitySummary | null;
  inviter: InviteInviter | null;
  expiresAt: string;
  maxUses: number | null;
  usedCount: number;
  remainingUses: number | null;
  status: number;
  statusLabel?: string;
  exhausted: boolean;
  createdAt: string;
}

/** INV-03 创建比赛邀请响应；token 只返回一次。 */
export interface InviteCreated {
  inviteUrl: string;
  token: string;
  expiresAt: string;
}

/** INV-02 响应；比赛邀请只返回 matchId。 */
export interface InviteAcceptResult {
  player: PlayerView;
  matchId: number | null;
}

/** MAT-03/MAT-12 返回的当前用户报名。 */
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

export interface RegistrationPlayer {
  id: number;
  name: string;
  jersey: number | null;
  position: number;
  positionLabel?: string;
  skill: number;
}

/** REG-05 名单行。 */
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

export interface AttendancePlayer {
  id: number;
  name: string;
  jersey: number | null;
  position: number;
  positionLabel?: string;
}

/** REG-04 本人考勤。 */
export interface Attendance {
  id: number;
  playerId: number;
  status: number;
  statusLabel?: string;
  source: number;
  sourceLabel?: string;
  recordedAt: string;
}

/** ATT-03 全队考勤行。 */
export interface AttendanceRow {
  id: number;
  player: AttendancePlayer;
  status: number;
  statusLabel?: string;
  source: number;
  sourceLabel?: string;
  recordedAt: string;
}

export interface MyMatchRegistration {
  registration?: Registration | null;
  attendance?: Attendance | null;
}

export interface PromotionResult {
  promotedPlayerId?: number | null;
  promoted: boolean;
}

export interface CancellationResult extends PromotionResult {
  cancelled: boolean;
}

export interface MatchStatusUpdate {
  status: number;
  version: number;
  manualStatus?: boolean;
  reason?: string;
  startAt?: string;
  endAt?: string;
}

export interface MatchSummary {
  id: number;
  title: string;
  type: number;
  typeLabel: string;
  startAt: string;
  endAt: string;
  venue: string;
  season: string;
  homeTeamName: string;
  awayTeamName: string;
  ourSide?: number | null;
  ourSideLabel?: string | null;
  scoreHome: number | null;
  scoreAway: number | null;
  resultText?: string | null;
  status: number;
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

/** 计分事件推导比分；无计分事件时为 null。 */
export interface DerivedScore {
  scoreHome: number | null;
  scoreAway: number | null;
}

export interface MatchDetail extends MatchSummary {
  format?: string;
  competition?: string | null;
  signupDeadline: string;
  cancelLock: string;
  version: number;
  derivedScore?: DerivedScore | null;
  myRegistration?: Registration | null;
}

export interface EventFormPlayer {
  id: number;
  name: string;
  jersey?: number | null;
  position?: number;
  positionLabel?: string;
}

export interface EventPlayer {
  id: number;
  name: string;
  jersey?: number | null;
  position?: number;
  positionLabel?: string;
}

export interface MatchEvent {
  id: number;
  type: number;
  typeLabel?: string;
  team: number;
  teamLabel?: string;
  player?: EventPlayer | null;
  assistPlayer?: EventPlayer | null;
  inPlayer?: EventPlayer | null;
  outPlayer?: EventPlayer | null;
  minute: number;
  half: number;
  halfLabel?: string;
  penalty: boolean;
  createdBy?: number | null;
  updatedAt?: string;
  version: number;
}

export interface EventCreate {
  type: number;
  team: number;
  playerId?: number | null;
  assistPlayerId?: number | null;
  inPlayerId?: number | null;
  outPlayerId?: number | null;
  minute: number;
  half: number;
  penalty: boolean;
}

export type EventUpdate = Partial<EventCreate> & { version: number };

export interface EventTimeline {
  items: MatchEvent[];
  derivedScore?: DerivedScore | null;
}

export interface PlayerPublic {
  id: number;
  name: string;
  jersey: number | null;
  position: number;
  positionLabel: string;
  secondaryPosition?: number | null;
  secondaryPositionLabel?: string | null;
  thirdPosition?: number | null;
  thirdPositionLabel?: string | null;
  region?: string | null;
  remark?: string | null;
  avatarUrl?: string | null;
  skill: number;
  type: number;
  appearances: number;
  matchCount: number;
}

/** PLR-10 公开球员身份字段；与 PLR-01 的 PlayerPublic 同源，仅去掉类型、出场数与场次数。 */
export type PlayerIdentity = Omit<PlayerPublic, 'type' | 'appearances' | 'matchCount'>;

/** PLR-10 单场个人数据；比分为有效比分，缺失时为 null。 */
export interface PlayerMatchRecord {
  matchId: number;
  startAt: string;
  season: string;
  seasonMatchNo: number;
  totalMatchNo: number;
  homeTeamName: string;
  awayTeamName: string;
  scoreHome: number | null;
  scoreAway: number | null;
  goals: number;
  assists: number;
}

/** PLR-10 响应：球员身份 + 所选赛季逐场记录（不分页）。 */
export interface PlayerMatchesView {
  player: PlayerIdentity;
  season: string;
  items: PlayerMatchRecord[];
}

export interface PlayerStats {
  playerId: number;
  season: string;
  appearances: number;
  goals: number;
  assists: number;
  updatedAt?: string;
}

export interface TeamStats {
  season: string;
  items: PlayerStats[];
}

/** STA-03 排行榜口径：赛季或生涯累计。 */
export type LeaderboardScope = 'season' | 'all';

/** 排行榜累计口径：生涯累计含当前赛季，历史累计不含当前赛季。 */
export interface LeaderboardTotals {
  appearances: number;
  goals: number;
  assists: number;
  ownGoals: number;
  internalAppearances: number;
  internalWins: number;
  winRate: number | null;
  goalsPerMatch: number;
  assistsPerMatch: number;
}

/** STA-03 LeaderboardEntry（05 §3.14）；排序与名次由前端按 02 §5.11 计算。 */
export interface LeaderboardEntry {
  playerId: number;
  name: string;
  jersey: number | null;
  position: number;
  positionLabel?: string;
  avatarUrl: string | null;
  appearances: number;
  goals: number;
  assists: number;
  ownGoals: number;
  internalAppearances: number;
  internalWins: number;
  /** 0–100 百分比，1 位小数；分母为 0 时为 null。 */
  winRate: number | null;
  /** 2 位小数；无出场为 0。 */
  goalsPerMatch: number;
  assistsPerMatch: number;
  /** 生涯累计（当前赛季 + 历史累计，不晚于当前自然年；未来赛季不计）；scope=all 时为 null。 */
  career: LeaderboardTotals | null;
  /** 历史累计（早于当前自然年，不含当前赛季）；scope=all 时为 null。 */
  history: LeaderboardTotals | null;
}

/** STA-03 响应；生涯累计时 season 为 null。 */
export interface Leaderboard {
  season: string | null;
  scope: LeaderboardScope;
  items: LeaderboardEntry[];
}

export interface Notification {
  id: number;
  type: number;
  typeLabel: string;
  title: string;
  body: string;
  refType?: string | null;
  refId?: number | null;
  readAt?: string | null;
  createdAt: string;
}

export interface NotificationReadResult {
  readAt: string;
}

export interface NotificationUnreadCount {
  count: number;
}

export interface NotificationReadAllResult {
  updated: number;
}

export interface MyRegistration {
  registration: RegistrationRow;
  match: MatchSummary;
}

export interface FormationSlot {
  slotKey: string;
  role: number;
  roleLabel: string;
  x: number;
  y: number;
}

export interface FormationTemplate {
  id: number;
  name: string;
  isPreset: boolean;
  baseTemplateId?: number | null;
  slots: FormationSlot[];
}

export interface LineupPlayer {
  id: number;
  name: string;
  jersey?: number | null;
  position: number;
  positionLabel?: string | null;
}

export interface LineupStarter {
  slotKey: string;
  player?: LineupPlayer | null;
}

/** LIN-01 只读阵容；对手方 starters 仅空槽位、bench 为空。 */
export interface LineupView {
  side: number;
  formation: FormationTemplate;
  starters: LineupStarter[];
  bench: LineupPlayer[];
}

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

/** 分组策略编码（0-按球员星级均衡；1-按位置均衡；2-按固定小组）。 */
export type GroupingStrategy = 0 | 1 | 2;

export interface GroupingView {
  teams: { A: GroupedPlayer[]; B: GroupedPlayer[] };
  diff: number;
  warnings: string[];
  savedAt?: string | null;
  strategy?: GroupingStrategy | null;
  strategyLabel?: string | null;
  /** 仅 strategy=2 返回：A/B 两侧的固定组（GRP-01）。 */
  fixedGroups?: { A: FixedGroupRef[]; B: FixedGroupRef[] } | null;
  /** 仅 strategy=2 返回：从机动池自动补位的来源。 */
  fills?: FixedGroupFill[] | null;
}

// ---- M20 季度固定小组（05 §3.21 FGR-01）----

/** 统计窗口：起（含）与统计日（含），格式 YYYY-MM-DD。 */
export interface FixedGroupStatsWindow {
  start: string;
  end: string;
}

/** FGR-01 成员快照；四项统计为生成时快照。 */
export interface FixedGroupMember {
  playerId: number;
  name: string;
  jersey: number | null;
  position: number | null;
  positionLabel: string | null;
  secondaryPosition: number | null;
  thirdPosition: number | null;
  avatarUrl: string | null;
  rankNo: number;
  attendancePresent: number;
  attendanceTotal: number;
  attendanceRate: number;
  star: number;
  winRate: number | null;
  goals: number;
  assists: number;
}

export interface FixedGroup {
  id: number;
  groupNo: number;
  name: string;
  members: FixedGroupMember[];
}

/** 无已公示周期时 quarter/publishedAt/statsWindow 为 null、groups/pool 为空。 */
export interface FixedGroupPublic {
  quarter: string | null;
  publishedAt: string | null;
  statsWindow: FixedGroupStatsWindow | null;
  groups: FixedGroup[];
  pool: FixedGroupMember[];
}

export interface FixedGroupRef {
  id: number;
  groupNo: number;
  name: string;
}

export interface FixedGroupFill {
  playerId: number;
  name: string;
  position: number | null;
  positionLabel: string | null;
  groupNo: string;
  reason: string;
}

export interface AvatarUploadView {
  objectKey: string;
  signedUrl: string;
}

// ---- M15 队内活动（05 §3.16）：列表与详情接口不内联名单，报名队列经 ACT-05 单独加载 ----

/** 0-聚餐；1-年会；2-其他。 */
export type ActivityType = 0 | 1 | 2;

/** 0-报名中；1-报名截止；2-已结束；3-已取消。 */
export type ActivityStatus = 0 | 1 | 2 | 3;

/** 0-已报名；1-已取消。 */
export type ActivitySignupStatus = 0 | 1;

export interface ActivitySignup {
  id: number;
  activityId: number;
  playerId: number;
  playerName: string;
  playerNo: number | null;
  avatarUrl: string | null;
  withFamily: boolean;
  familyNote: string | null;
  status: ActivitySignupStatus;
  statusLabel: string;
  signedUpAt: string;
}

export interface ActivitySummary {
  id: number;
  title: string;
  type: ActivityType;
  typeLabel: string;
  startAt: string;
  endAt: string | null;
  signupDeadline: string;
  /** 只计报名人数，不含家属；创建未传时默认 50。 */
  capacity: number;
  /** 活动级开关；关闭时报名不展示家属选项。 */
  familyAllowed: boolean;
  costPerPerson: number | null;
  location: string;
  /** 按展示顺序现签，0–10 项。 */
  locationImageUrls: string[];
  description: string | null;
  status: ActivityStatus;
  statusLabel: string;
  signupCount: number;
  signupOpen: boolean;
  /** ACT-13 乐观锁版本；详情的状态修改回传。 */
  version: number;
  /** 仅登录时返回。 */
  mySignup?: ActivitySignup | null;
}

export type ActivityDetail = ActivitySummary;

// ---- M16 账本（05 §3.17）：C 端只读 ----

/** 0-收入；1-支出。 */
export type LedgerType = 0 | 1;

/** 分类方向：0-收入；1-支出；null-通用。 */
export type LedgerDirection = LedgerType | null;

export interface LedgerCategory {
  id: number;
  name: string;
  direction: LedgerDirection;
  directionLabel: string | null;
  sortNo: number;
  isActive: boolean;
  entryCount: number;
}

export interface LedgerEntry {
  id: number;
  type: LedgerType;
  typeLabel: string;
  categoryId: number;
  categoryName: string;
  categoryDirection: LedgerDirection;
  amount: number;
  description: string;
  occurredAt: string;
  playerId: number | null;
  playerName: string | null;
  activityId: number | null;
  activityTitle: string | null;
  version: number;
}

/** 余额 = 收入 − 支出，无期初余额。 */
export interface LedgerSummary {
  income: number;
  expense: number;
  balance: number;
}

/** LED-13：按自然日聚合的收支小计；只返回有流水的日期。 */
export interface LedgerDailyTotal {
  /** YYYY-MM-DD（Asia/Shanghai）。 */
  date: string;
  income: number;
  expense: number;
}

export type LedgerPeriod = 'week' | 'month' | 'year' | 'custom';

export type LedgerTrendGranularity = 'day' | 'month';

export interface LedgerTrendPoint {
  start: string;
  income: number;
  expense: number;
}

/** LED-14：周期统计与上一周期对比。 */
export interface LedgerStatistics {
  period: LedgerPeriod;
  from: string;
  to: string;
  previousFrom: string;
  previousTo: string;
  income: number;
  expense: number;
  balance: number;
  incomeCount: number;
  expenseCount: number;
  previousIncome: number;
  previousExpense: number;
  previousBalance: number;
  trendGranularity: LedgerTrendGranularity;
  trend: LedgerTrendPoint[];
}

// ---- M17 动态与相册（05 §3.18 CNT-01~13） ----

export interface AlbumSummary {
  id: number;
  title: string;
  matchId: number | null;
  activityId: number | null;
  /** 归属比赛/活动标题；归属对象已删除时为 null。 */
  ownerName: string | null;
  coverThumbnailUrl: string | null;
  photoCount: number;
  createdBy: number;
  createdAt: string;
}

export interface AlbumDetail extends AlbumSummary {
  /** 封面原图（不带缩略处理）。 */
  coverUrl: string | null;
}

export interface AlbumPhoto {
  id: number;
  thumbnailUrl: string;
  originalUrl: string;
  uploadedBy: number;
  uploaderName: string;
  createdAt: string;
}

export interface AlbumPhotoUpload {
  photo: AlbumPhoto;
  photoCount: number;
}

export interface AlbumDeleteResult {
  deleted: boolean;
  deletedPhotos: number;
}

export interface AlbumPhotoDeleteResult {
  deleted: boolean;
  coverReset: boolean;
}

export interface PostAuthor {
  id: number;
  name: string;
  avatarUrl: string | null;
}

/** CNT-09/10：列表与发布共用同一结构。 */
export interface ContentPost {
  id: number;
  author: PostAuthor;
  content: string;
  /** 引用的相册；相册已删除时为 null，正文保留。 */
  album: AlbumSummary | null;
  likeCount: number;
  likedByMe: boolean;
  createdAt: string;
}

export interface PostLikeResult {
  liked: boolean;
  likeCount: number;
}

// ---- M18 投票（05 §3.19 VOT-01~04；镜像 packages/shared/src/vote.ts，仅 C 端） ----

/** 0-进行中；1-已结束；2-已取消。终态不可重开（P-174）。 */
export type VoteStatus = 0 | 1 | 2;

/** VOT-01：列表卡不内联 description 与选项明细。 */
export interface VoteSummary {
  id: number;
  title: string;
  status: VoteStatus;
  statusLabel: string;
  deadlineAt: string;
  maxChoices: number;
  optionCount: number;
  votedCount: number;
  eligibleCount: number;
  /** 由 status 与 deadline_at 派生；进行中但已过截止时展示口径按终态。 */
  closed: boolean;
  balloted: boolean;
  /** P-176 三态：0-未投；1-已投；2-已撤。 */
  ballotState: number;
  ballotStateLabel: string;
  /** P-179 创建时间：列表卡展示。 */
  createdAt: string;
}

export interface VoteOptionView {
  id: number;
  label: string;
  /** 选项原图 15 分钟签名 URL；无图为 null。 */
  imageUrl: string | null;
  votes: number;
  /** 0–100 百分比，一位小数；无票为 0。 */
  share: number;
}

/** VOT-02/03：写响应即最新详情。 */
export interface VoteDetail {
  id: number;
  title: string;
  description: string;
  status: VoteStatus;
  statusLabel: string;
  deadlineAt: string;
  maxChoices: number;
  optionCount: number;
  votedCount: number;
  eligibleCount: number;
  closed: boolean;
  myChoiceOptionIds: number[];
  options: VoteOptionView[];
  version: number;
  createdAt: string;
}

// ---- M19 赞助（05 §3.20 SPA-01；公开墙，镜像 packages/shared/src/sponsor.ts） ----

/** 0-白金赞助；1-黄金赞助；2-特别支持。 */
export type SponsorTier = 0 | 1 | 2;

export interface SponsorPublic {
  id: number;
  name: string;
  tier: SponsorTier;
  /** 英文枚举名（PLATINUM/GOLD/SPECIAL_SUPPORT），中文由前端映射。 */
  tierLabel: string;
  logoUrl: string;
  description: string;
}

export interface SponsorTierGroup {
  tier: SponsorTier;
  tierLabel: string;
  items: SponsorPublic[];
}

export interface SponsorPublicList {
  groups: SponsorTierGroup[];
}

/** M21 球队看板（05 §3.22 DBD-01）。 */
export interface TeamDashboardWindow {
  fromMonth: string;
  toMonth: string;
}

export interface DashboardPositionCount {
  position: number;
  positionLabel: string;
  count: number;
}

export interface DashboardRegionCount {
  region: string | null;
  regionLabel: string;
  count: number;
}

export interface DashboardSeasonGoalsAssists {
  season: string;
  goals: number;
  assists: number;
}

/** 近 12 个自然月的进球/助攻（P-223）。 */
export interface DashboardMonthlyGoalsAssists {
  month: string;
  goals: number;
  assists: number;
}

export interface DashboardMatchRegistration {
  matchId: number;
  title: string;
  startAt: string;
  season: string;
  seasonMatchNo: number | null;
  formalCount: number;
  guestCount: number;
}

export interface DashboardMonthlyLedger {
  month: string;
  income: number;
  expense: number;
}

export interface DashboardChartVisibility {
  members: boolean;
  positions: boolean;
  goals: boolean;
  monthlyGoals: boolean;
  registrations: boolean;
  regions: boolean;
  ledger: boolean;
}

export interface DashboardMemberCounts {
  formalCount: number;
  guestCount: number;
}

/** M11 首页功能菜单显隐（05 §3.12 SET-03）；键与 shared/src/home-menu.ts 同值。 */
export const HOME_MENU_KEYS = [
  'activities',
  'ledger',
  'posts',
  'sponsors',
  'votes',
  'dashboard',
  'leaderboards',
  'cooperation',
  'fixedGroups',
  'groupingRules',
] as const;

export type HomeMenuKey = (typeof HOME_MENU_KEYS)[number];

export type HomeMenuVisibility = Record<HomeMenuKey, boolean>;

export interface HomeMenusResponse {
  homeMenus: HomeMenuVisibility;
}

/** 小程序最低可用版本 SET-04（05 §3.12）；空字符串表示不限制。 */
export interface AppVersionView {
  minVersion: string;
}

/** 相互配合（助攻）COOP-01（02 §5.21）。 */
export interface CooperationPlayer {
  playerId: number;
  name: string;
  jersey: number | null;
  assists: number;
  assistedGoals: number;
}

export interface CooperationCell {
  fromPlayerId: number;
  toPlayerId: number;
  count: number;
}

export interface CooperationPair {
  firstPlayerId: number;
  secondPlayerId: number;
  total: number;
  firstToSecond: number;
  secondToFirst: number;
}

export interface CooperationView {
  players: CooperationPlayer[];
  cells: CooperationCell[];
  topPairs: CooperationPair[];
  totalAssists: number;
  guestInvolvedAssists: number;
}

export interface TeamDashboard {
  window: TeamDashboardWindow;
  charts: DashboardChartVisibility;
  members: DashboardMemberCounts;
  positions: DashboardPositionCount[];
  regions: DashboardRegionCount[];
  seasonGoalsAssists: DashboardSeasonGoalsAssists[];
  monthlyGoalsAssists: DashboardMonthlyGoalsAssists[];
  matchRegistrations: DashboardMatchRegistration[];
  ledgerMonthly: DashboardMonthlyLedger[];
}

export interface MessagePublic {
  id: number;
  title: string;
  content: string;
  publishedAt: string | null;
}

export interface MessagePublicList {
  items: MessagePublic[];
}
