import type {
  Attendance,
  AttendanceRow,
  EventCreate,
  EventFormPlayer,
  GroupingView,
  InviteCreated,
  LineupView,
  MatchDetail,
  MatchEvent,
  Registration,
  RegistrationRow,
} from '../../types/api';
import { errorMessage } from '../../utils/api-errors';
import { openRelatedAlbum } from '../../utils/content-entry';
import {
  buildGroupingBoard,
  groupingSummaryOf,
  type GroupingBoardView,
} from '../../utils/grouping-view';
import { createGuardedLoads, type GuardedLoads } from '../../utils/guarded-load';
import { inviteLandingPath, type InvitePayload } from '../../utils/invite';
import {
  closeInviteSheet,
  initialInviteShareData,
  openInviteSheet,
  submitInviteSheet,
} from '../../utils/invite-share';
import { confirmDialog } from '../../utils/confirm';
import { matchDetailUrl, PAGE_PATHS } from '../../utils/routes';
import { eventDeleteAllowed } from '../../utils/event-form';
import { createEventEditGate, deriveMatchDetailState } from '../../utils/match-detail-state';
import {
  MATCH_TIMELINE_COVER,
  SHARE_COVER_FALLBACK,
  buildShareCoverData,
  renderShareCover,
} from '../../utils/match-invite-cover';
import { SHARE_COVER_HEIGHT, SHARE_COVER_WIDTH, generateShareCover } from '../../utils/share-cover';
import {
  enableShareMenu,
  encodeShareQuery,
  friendShareOf,
  hideTimelineShare,
  matchShareCoverUrl,
  shareToFriend,
  timelineShareOf,
  type ShareCoverRatio,
  type ShareTarget,
} from '../../utils/share';
import { buildLineupBoard, type LineupBoardView } from '../../utils/lineup-view';
import { playerMatchesUrl } from '../../utils/player-matches';
import { positiveId, seasonYear } from '../../utils/query';
import { currentSeason } from '../../utils/season';
import {
  buildEventRows,
  buildMatchDetailHeader,
  buildRosterView,
  type EventRowView,
  type MatchDetailHeaderView,
  type RosterView,
} from '../../utils/match-detail-view';
import {
  createMatchInvite,
  fetchEvents,
  fetchFullRoster,
  fetchGrouping,
  fetchLineup,
  fetchMatchDetail,
  fetchMyMatchRegistration,
} from '../../utils/api-client';
import { isInternalMatchType } from '../../utils/match-type';
import { statusOptions, type StatusOption } from '../../utils/match-status';
import { attendanceText } from '../../utils/presentation';
import {
  ATTENDANCE_CHECKIN_OWN,
  ATTENDANCE_VIEW_ANY,
  EVENT_CREATE_OWN,
  EVENT_DELETE_ANY,
  EVENT_EDIT_ANY,
  EVENT_EDIT_OWN,
  GROUPING_VIEW_ANY,
  LINEUP_VIEW_ANY,
  MATCH_EDIT_ANY,
  MATCH_STATUS_ANY,
  hasPermission,
  isPending,
} from '../../utils/permissions';
import { cancel, confirmCancel, signup } from '../../utils/registration-writes';
import {
  REGISTRATION_STATUS,
  type CancelDecision,
  type SignupDecision,
} from '../../utils/registration';
import { buildRoster, type RosterSections } from '../../utils/roster';
import { getUser, getPlayer, getPermissions, sessionReady } from '../../utils/session';
import * as actions from './actions';
import type { QueueView } from '../../utils/match-view';
import { queuesOf } from '../../utils/match-view';

type TabKey = 'overview' | 'events' | 'lineup' | 'grouping';

interface LineupSideState {
  view: LineupView | null;
  loading: boolean;
  error: string;
  sideSeq: number;
}

/** 名单 loader 的返回值：完整名单或本人视角，都是空态之外的成功结果。 */
interface RosterLoad {
  sections: RosterSections;
  confirmed: RegistrationRow[];
  /** 完整名单已成功加载才可排除外挂；未知时阵容/分组不生成球员链接。 */
  guestsResolved: boolean;
  attendanceError?: string;
}

const EMPTY_ROSTER_VIEW = buildRosterView(buildRoster([], [], []));

function toast(title: string): void {
  wx.showToast({ title, icon: 'none' });
}

function guestIdsOf(roster: RosterView): ReadonlySet<number> {
  return new Set(roster.guest.map((row) => row.playerId));
}

/** 分组卡摘要与列表状态同步更新，避免调用方遗漏 `groupingSummary`。 */
function groupingStateOf(board: GroupingBoardView | null, match: MatchDetail | null) {
  return { groupingBoard: board, groupingSummary: groupingSummaryOf(board, match) };
}

function ownRosterRows(
  registration: Registration | null,
  attendance: Attendance | null,
): { confirmed: RegistrationRow[]; waitlist: RegistrationRow[]; attendance: AttendanceRow[] } {
  const player = getPlayer();
  if (!registration || !player) {
    return { confirmed: [], waitlist: [], attendance: [] };
  }
  const row: RegistrationRow = {
    id: registration.id,
    player: {
      id: player.id,
      name: player.name,
      jersey: player.jersey,
      position: player.position,
      positionLabel: player.positionLabel,
      skill: player.skill,
    },
    type: registration.type,
    typeLabel: registration.typeLabel,
    status: registration.status,
    statusLabel: registration.statusLabel,
    registeredAt: registration.registeredAt,
    cancelledAt: registration.cancelledAt,
  };
  const attendanceRows: AttendanceRow[] = attendance
    ? [
        {
          id: attendance.id,
          player: {
            id: player.id,
            name: player.name,
            jersey: player.jersey,
            position: player.position,
            positionLabel: player.positionLabel,
          },
          status: attendance.status,
          statusLabel: attendance.statusLabel,
          source: attendance.source,
          sourceLabel: attendance.sourceLabel,
          recordedAt: attendance.recordedAt,
        },
      ]
    : [];
  return {
    confirmed: registration.status === REGISTRATION_STATUS.CONFIRMED ? [row] : [],
    waitlist: registration.status === REGISTRATION_STATUS.WAITLISTED ? [row] : [],
    attendance: attendanceRows,
  };
}

/** 事件表单球员候选：确认名单去重后转成精简球员。 */
function eventPlayersOf(confirmed: RegistrationRow[]): EventFormPlayer[] {
  const seen = new Set<number>();
  const players: EventFormPlayer[] = [];
  for (const row of confirmed) {
    if (seen.has(row.player.id)) {
      continue;
    }
    seen.add(row.player.id);
    players.push({
      id: row.player.id,
      name: row.player.name,
      jersey: row.player.jersey,
      position: row.player.position,
      positionLabel: row.player.positionLabel,
    });
  }
  return players;
}

Page({
  data: {
    id: 0,
    seq: 0,
    loading: true,
    error: '',
    notFound: false,
    detail: null as MatchDetail | null,
    header: null as MatchDetailHeaderView | null,
    activeTab: 'overview' as TabKey,
    tabs: [] as { key: TabKey; label: string }[],
    derivedScore: null as { scoreHome: number | null; scoreAway: number | null } | null,
    authenticated: false,
    pending: false,
    canCheckInPerm: false,
    canViewRoster: false,
    canCreatePerm: false,
    canEditOwnPerm: false,
    hasEditAnyPerm: false,
    hasDeleteAnyPerm: false,
    canCreateEvent: false,
    showEventCreate: false,
    eventDisabledReason: '',
    canChangeStatus: false,
    canViewContent: false,
    photoBusy: false,
    canInvite: false,
    ...initialInviteShareData(),
    shareCoverPath: SHARE_COVER_FALLBACK,
    shareCoverReady: true,
    shareCoverStyle: `width:${SHARE_COVER_WIDTH}px;height:${SHARE_COVER_HEIGHT}px;`,
    canEditAny: false,
    canViewLineup: false,
    canViewGrouping: false,
    ownPlayerId: 0,
    registration: null as Registration | null,
    attendance: null as Attendance | null,
    hasActiveRegistration: false,
    signup: null as SignupDecision | null,
    cancel: null as CancelDecision | null,
    queues: [] as QueueView[],
    checkInOpen: false,
    checkInClosed: false,
    checkInHint: '',
    attendanceText: '',
    registrationStatusText: '',
    registrationTone: 'muted',
    actionMessage: '',
    actionError: '',
    signupBusy: false,
    cancelBusy: false,
    checkInBusy: false,
    roster: EMPTY_ROSTER_VIEW as RosterView,
    guestsResolved: false,
    rosterLoading: false,
    rosterError: '',
    attendanceError: '',
    rawEvents: [] as MatchEvent[],
    events: [] as EventRowView[],
    eventsLoading: false,
    eventsError: '',
    eventStats: { goals: 0, cards: 0, subs: 0 },
    eventFormOpen: false,
    editingEvent: null as MatchEvent | null,
    editingVersion: 0,
    eventPlayers: [] as EventFormPlayer[],
    eventGrouping: null as GroupingView | null,
    eventBusy: false,
    eventError: '',
    lineupSide: 0,
    lineupRaw: null as LineupView | null,
    lineup: null as LineupBoardView | null,
    lineupLoading: false,
    lineupError: '',
    grouping: null as GroupingView | null,
    ...groupingStateOf(null, null),
    groupingLoading: false,
    groupingError: '',
    statusOpen: false,
    statusOptions: [] as StatusOption[],
    statusBusy: false,
    statusError: '',
  },

  /** 四个 loader + 封面 + 30 秒窗口周期共用的代次登记表；懒创建，卸载后连同页面实例一起回收。 */
  loadRegistry: null as GuardedLoads | null,
  /** 阵容按侧别缓存原始视图与加载状态；切换已加载侧别直接复用，避免反复 loading 卸载闪屏。 */
  lineupSides: {} as Record<number, LineupSideState>,

  lineupSideState(side: number): LineupSideState {
    let state = this.lineupSides[side];
    if (!state) {
      state = { view: null, loading: false, error: '', sideSeq: 0 };
      this.lineupSides[side] = state;
    }
    return state;
  },

  guardedLoads(): GuardedLoads {
    if (!this.loadRegistry) {
      this.loadRegistry = createGuardedLoads((patch) => this.setData(patch));
    }
    return this.loadRegistry;
  },

  onLoad(query: Record<string, string | undefined>) {
    this.lineupSides = {};
    enableShareMenu();
    const id = Number(query.id || 0);
    this.setData({ id });
    // 30 秒窗口状态同步；生命周期（onShow/onHide/onUnload）由 guarded-load 统一管。
    this.guardedLoads().every(30_000, () => this.syncWindowState());
    if (!id) {
      hideTimelineShare();
      this.setData({ loading: false, notFound: true });
      return;
    }
    void this.load(false);
  },

  onShow() {
    this.guardedLoads().show();
    if (this.data.detail) {
      this.syncWindowState();
    }
  },

  onHide() {
    this.guardedLoads().hide();
  },

  onUnload() {
    // 递增 seq 后迟到的主加载响应被丢弃；loader、封面与周期在 dispose 一并过期，页面已卸载，无需 setData。
    this.data.seq += 1;
    this.guardedLoads().dispose();
  },

  onPullDownRefresh() {
    void this.load(true).then(() => wx.stopPullDownRefresh());
  },

  async load(silent: boolean): Promise<void> {
    const seq = this.data.seq + 1;
    const currentLineupSide = this.data.lineupSide;
    const currentLineupView = this.lineupSides[currentLineupSide]?.view;
    const lineupWasLoading = Boolean(this.lineupSides[currentLineupSide]?.loading);
    // 只作废三个 loader 与阵容在途结果；封面（key 'cover'）跨 reload 保留，与旧版独立代次一致。
    for (const key of ['roster', 'events', 'grouping']) {
      this.guardedLoads().invalidate(key);
    }
    // 只保留当前侧阵容缓存并静默刷新，另一侧随刷新清空避免展示过期数据。
    this.lineupSides = currentLineupView
      ? {
          [currentLineupSide]: {
            view: currentLineupView,
            loading: false,
            error: '',
            sideSeq: 0,
          },
        }
      : {};
    this.setData({
      seq,
      rosterLoading: false,
      eventsLoading: false,
      lineupLoading: false,
      groupingLoading: false,
      ...(silent && this.data.detail
        ? {}
        : {
            loading: true,
            error: '',
            notFound: false,
            detail: null,
            header: null,
            ...groupingStateOf(null, null),
            roster: EMPTY_ROSTER_VIEW,
            guestsResolved: false,
            events: [],
            rawEvents: [],
          }),
    });
    try {
      await sessionReady();
      const detail = await fetchMatchDetail(this.data.id);
      if (seq !== this.data.seq) {
        return;
      }
      const user = getUser();
      const authenticated = user !== null;
      const pending = isPending(user?.status);
      const permissions = getPermissions();
      const canViewRoster =
        authenticated && !pending && hasPermission(permissions, ATTENDANCE_VIEW_ANY);
      const canViewGrouping =
        authenticated &&
        hasPermission(permissions, GROUPING_VIEW_ANY) &&
        isInternalMatchType(detail.type);

      let registration = detail.myRegistration ?? null;
      let attendance: Attendance | null = null;
      if (authenticated && !pending) {
        const mine = await fetchMyMatchRegistration(this.data.id);
        if (seq !== this.data.seq) {
          return;
        }
        registration = mine.registration ?? null;
        attendance = mine.attendance ?? null;
      }

      const tabs: { key: TabKey; label: string }[] = [
        { key: 'overview', label: '概览' },
        { key: 'events', label: '事件' },
      ];
      if (authenticated && hasPermission(permissions, LINEUP_VIEW_ANY)) {
        tabs.push({ key: 'lineup', label: '阵容' });
      }
      if (canViewGrouping) {
        tabs.push({ key: 'grouping', label: '分组' });
      }
      const activeTab = tabs.some((tab) => tab.key === this.data.activeTab)
        ? this.data.activeTab
        : 'overview';

      this.setData({
        loading: false,
        notFound: false,
        detail,
        header: buildMatchDetailHeader(detail, detail.derivedScore ?? null),
        ...groupingStateOf(this.data.groupingBoard, detail),
        queues: queuesOf(detail),
        authenticated,
        pending,
        registration,
        attendance,
        attendanceText: attendanceText(attendance),
        canCheckInPerm: hasPermission(permissions, ATTENDANCE_CHECKIN_OWN),
        canViewRoster,
        canCreatePerm:
          hasPermission(permissions, EVENT_CREATE_OWN) ||
          hasPermission(permissions, EVENT_EDIT_ANY),
        canEditOwnPerm: hasPermission(permissions, EVENT_EDIT_OWN),
        hasEditAnyPerm: hasPermission(permissions, EVENT_EDIT_ANY),
        hasDeleteAnyPerm: hasPermission(permissions, EVENT_DELETE_ANY),
        // canCreateEvent/showEventCreate 等窗口派生不在这里算：紧随其后的
        // syncWindowState() 是唯一装配点（utils/match-detail-state）。
        canChangeStatus: authenticated && hasPermission(permissions, MATCH_STATUS_ANY),
        canEditAny: hasPermission(permissions, MATCH_EDIT_ANY),
        canViewLineup: authenticated && hasPermission(permissions, LINEUP_VIEW_ANY),
        canViewGrouping,
        ownPlayerId: getPlayer()?.id ?? 0,
        tabs,
        activeTab,
        statusOptions: statusOptions({
          currentStatus: detail.status,
          canEditAny: hasPermission(permissions, MATCH_EDIT_ANY),
        }),
        ...(silent ? {} : { actionError: '', actionMessage: '' }),
      });
      this.syncWindowState();

      void this.loadRoster();
      // 等待事件刷新完成，冲突重试时 rawEvents 已是最新，editingVersion 不会拿到旧值。
      await this.loadEvents();
      if (currentLineupView || lineupWasLoading) {
        void this.loadLineup(currentLineupSide, { silent: Boolean(currentLineupView) });
      }
      if (this.data.grouping) {
        void this.loadGrouping();
      }
    } catch (error) {
      if (seq !== this.data.seq) {
        return;
      }
      if (
        error instanceof Error &&
        'statusCode' in error &&
        (error as { statusCode: number }).statusCode === 404
      ) {
        hideTimelineShare();
        this.setData({
          loading: false,
          notFound: true,
          detail: null,
          header: null,
          ...groupingStateOf(null, null),
          roster: EMPTY_ROSTER_VIEW,
          guestsResolved: false,
          events: [],
          rawEvents: [],
          eventPlayers: [],
        });
        return;
      }
      if (silent && this.data.detail) {
        this.setData({ loading: false });
        toast(errorMessage(error, '刷新失败，请稍后重试'));
        return;
      }
      this.setData({
        loading: false,
        error: errorMessage(error, '加载失败，请稍后重试'),
        detail: null,
        header: null,
        ...groupingStateOf(null, null),
      });
    }
  },

  async loadRoster(): Promise<void> {
    const detail = this.data.detail;
    if (!detail) {
      return;
    }
    await this.guardedLoads().run<RosterLoad>({
      key: 'roster',
      errorText: '名单加载失败，请稍后重试',
      begin: { attendanceError: '' },
      fallback: { roster: EMPTY_ROSTER_VIEW, guestsResolved: false },
      fetch: async () => {
        if (!this.data.authenticated || this.data.pending) {
          return { sections: buildRoster([], [], []), confirmed: [], guestsResolved: false };
        }
        if (this.data.canViewRoster) {
          // 已取消比赛不展示名单，但仍需读取名单识别外挂，避免阵容/分组的球员跳转误链外挂。
          const full = await fetchFullRoster(this.data.id);
          return {
            sections: buildRoster(full.confirmed, full.waitlist, full.attendance),
            confirmed: full.confirmed,
            guestsResolved: true,
            attendanceError: full.attendanceError,
          };
        }
        const own = ownRosterRows(this.data.registration, this.data.attendance);
        return {
          sections: buildRoster(own.confirmed, own.waitlist, own.attendance),
          confirmed: own.confirmed,
          guestsResolved: false,
        };
      },
      map: (loaded) => {
        const roster = buildRosterView(loaded.sections);
        const guestIds = loaded.guestsResolved ? guestIdsOf(roster) : null;
        const lineup =
          detail && this.data.lineupRaw
            ? (this.buildLineupFor(this.data.lineupRaw, this.lineupEvents(), guestIds) ??
              this.data.lineup)
            : this.data.lineup;
        const groupingBoard =
          detail && this.data.grouping
            ? buildGroupingBoard(this.data.grouping, detail, guestIds)
            : this.data.groupingBoard;
        return {
          roster,
          guestsResolved: loaded.guestsResolved,
          lineup,
          ...groupingStateOf(groupingBoard, detail),
          eventPlayers: eventPlayersOf(loaded.confirmed),
          ...(loaded.attendanceError === undefined
            ? {}
            : { attendanceError: loaded.attendanceError }),
        };
      },
      after: () => this.syncWindowState(),
    });
  },

  /** 供阵容标识使用的事件：事件加载中或失败时返回空数组，按无标识展示（P-266）。 */
  lineupEvents(): readonly MatchEvent[] {
    return this.data.eventsLoading || this.data.eventsError ? [] : this.data.rawEvents;
  },

  /** 用给定事件重建阵容视图（P-266 进球/助攻标识）；guestIds 缺省按当前名单状态解析。 */
  buildLineupFor(
    raw: LineupView,
    events: readonly MatchEvent[],
    guestIds?: ReadonlySet<number> | null,
  ): LineupBoardView | null {
    const detail = this.data.detail;
    if (!detail) {
      return null;
    }
    const resolvedGuests =
      guestIds === undefined
        ? this.data.guestsResolved
          ? guestIdsOf(this.data.roster)
          : null
        : guestIds;
    return buildLineupBoard(raw, detail, resolvedGuests, events);
  },

  async loadEvents(): Promise<void> {
    await this.guardedLoads().run({
      key: 'events',
      errorText: '事件加载失败，请稍后重试',
      begin: () => {
        const raw = this.data.lineupRaw;
        const lineup = raw ? this.buildLineupFor(raw, []) : null;
        return lineup ? { lineup } : {};
      },
      fetch: () => fetchEvents(this.data.id),
      fail: (_error, message) => {
        const raw = this.data.lineupRaw;
        const lineup = raw ? this.buildLineupFor(raw, []) : null;
        return {
          eventsError: message,
          ...(lineup ? { lineup } : {}),
        };
      },
      map: (timeline) => {
        const derived = timeline.derivedScore ?? null;
        const detail = this.data.detail;
        const raw = this.data.lineupRaw;
        const lineup = raw ? this.buildLineupFor(raw, timeline.items) : null;
        return {
          rawEvents: timeline.items,
          derivedScore: derived,
          ...(lineup ? { lineup } : {}),
          eventStats: {
            goals: timeline.items.filter((event) => event.type === 0).length,
            cards: timeline.items.filter((event) => event.type === 3 || event.type === 4).length,
            subs: timeline.items.filter((event) => event.type === 2).length,
          },
          ...(detail ? { header: buildMatchDetailHeader(detail, derived) } : {}),
        };
      },
      after: () => this.refreshEventRows(),
    });
  },

  refreshEventRows(): void {
    const detail = this.data.detail;
    if (!detail) {
      return;
    }
    const gate = this.eventGate(detail);
    const canDelete = this.eventDeleteGate();
    const now = Date.now();
    this.setData({
      events: buildEventRows(this.data.rawEvents, detail, {
        canEdit: (event) => gate(event, now),
        canDelete: () => canDelete,
      }),
    });
  },

  /** 事件可编辑门禁的单份装配：输入只取 detail 与页面身份，now 由调用处注入。 */
  eventGate(detail: MatchDetail) {
    return createEventEditGate({
      matchStatus: detail.status,
      endAt: detail.endAt,
      ownPlayerId: this.data.ownPlayerId || null,
      hasEditOwn: this.data.canEditOwnPerm,
      hasEditAny: this.data.hasEditAnyPerm,
    });
  },

  /** 事件删除门禁：持 event:delete:any 且比赛未取消/延期。 */
  eventDeleteGate(): boolean {
    return eventDeleteAllowed({
      closed: this.data.checkInClosed,
      hasDeleteAny: this.data.hasDeleteAnyPerm,
    });
  },

  syncWindowState(): void {
    const detail = this.data.detail;
    if (!detail) {
      return;
    }
    this.setData(
      deriveMatchDetailState({
        detail,
        registration: this.data.registration,
        attendance: this.data.attendance,
        authenticated: this.data.authenticated,
        pending: this.data.pending,
        permissions: getPermissions(),
        user: getUser(),
        playerType: getPlayer()?.type ?? null,
        now: Date.now(),
      }),
    );
    this.refreshEventRows();
  },

  retry() {
    void this.load(false);
  },

  switchTab(event: WechatMiniprogram.BaseEvent) {
    const key = String(event.currentTarget.dataset.key) as TabKey;
    this.setData({ activeTab: key });
    if (key === 'lineup' && !this.data.lineup && !this.data.lineupLoading) {
      const detail = this.data.detail;
      const side = detail && isInternalMatchType(detail.type) ? 0 : (detail?.ourSide ?? 0);
      void this.loadLineup(side);
    }
    if (key === 'grouping' && !this.data.grouping && !this.data.groupingLoading) {
      void this.loadGrouping();
    }
  },

  /** 写操作结果落地：成功写 patch、提示并重载；冲突失败重载后按需重取事件版本。 */
  async applyWriteOutcome(outcome: actions.WriteOutcome): Promise<void> {
    if (outcome.ok) {
      if (Object.keys(outcome.patch).length > 0) {
        this.setData(outcome.patch);
      }
      if (outcome.toast) {
        toast(outcome.toast);
      }
      await this.load(true);
      return;
    }
    if (!outcome.reload) {
      return;
    }
    await this.load(true);
    if (outcome.refreshEventId !== null) {
      const version = actions.refreshedEventVersion(this.data.rawEvents, outcome.refreshEventId);
      if (version !== null) {
        this.setData({ editingVersion: version });
      }
    }
  },

  async signupNow(): Promise<void> {
    const state = this.data.signup;
    if (
      this.data.signupBusy ||
      !state ||
      !state.visible ||
      state.action !== 'signup' ||
      state.disabled
    ) {
      return;
    }
    const detail = this.data.detail;
    if (!detail) {
      return;
    }
    this.setData({ signupBusy: true, actionError: '', actionMessage: '' });
    try {
      // 比赛详情报名成功不提示，仅静默刷新页面状态。
      const outcome = await signup(detail.id, { silent: true });
      if (!outcome.ok) {
        this.setData({ actionError: outcome.error });
      }
      await this.applyWriteOutcome(outcome);
    } finally {
      this.setData({ signupBusy: false });
    }
  },

  async cancelNow(): Promise<void> {
    if (this.data.cancelBusy) {
      return;
    }
    const detail = this.data.detail;
    const cancelDecision = this.data.cancel;
    if (!detail || !cancelDecision?.visible || cancelDecision.disabled) {
      return;
    }
    if (!(await confirmCancel(cancelDecision.label))) {
      return;
    }
    const cancelledStatus = this.data.registration?.status ?? null;
    this.setData({ cancelBusy: true, actionError: '', actionMessage: '' });
    try {
      const outcome = await cancel({ matchId: detail.id, cancelledStatus });
      if (!outcome.ok) {
        this.setData({ actionError: outcome.error });
      }
      await this.applyWriteOutcome(outcome);
    } finally {
      this.setData({ cancelBusy: false });
    }
  },

  async checkInNow(): Promise<void> {
    if (this.data.checkInBusy || !this.data.checkInOpen) {
      return;
    }
    this.setData({ checkInBusy: true, actionError: '', actionMessage: '' });
    try {
      const outcome = await actions.checkIn(this.data.id);
      if (!outcome.ok) {
        this.setData({ actionError: outcome.error });
      }
      await this.applyWriteOutcome(outcome);
    } finally {
      this.setData({ checkInBusy: false });
    }
  },

  openStatus() {
    if (!this.data.canChangeStatus) {
      return;
    }
    this.setData({ statusOpen: true, statusError: '' });
  },

  closeStatus() {
    this.setData({ statusOpen: false });
  },

  async submitStatus(body: {
    status: number;
    reason?: string;
    startAt?: string;
    endAt?: string;
  }): Promise<void> {
    const detail = this.data.detail;
    if (!detail || this.data.statusBusy) {
      return;
    }
    this.setData({ statusBusy: true, statusError: '' });
    try {
      const outcome = await actions.changeStatus({
        matchId: detail.id,
        version: detail.version,
        ...body,
      });
      if (!outcome.ok) {
        this.setData({ statusError: outcome.error });
      }
      await this.applyWriteOutcome(outcome);
    } finally {
      this.setData({ statusBusy: false });
    }
  },

  onStatusChange(event: WechatMiniprogram.CustomEvent) {
    void this.submitStatus({ status: Number(event.detail.status) });
  },

  onStatusPostpone(event: WechatMiniprogram.CustomEvent) {
    void this.submitStatus({
      status: 5,
      startAt: String(event.detail.startAt),
      endAt: String(event.detail.endAt),
    });
  },

  onStatusCancel(event: WechatMiniprogram.CustomEvent) {
    void this.submitStatus({ status: 6, reason: String(event.detail.reason) });
  },

  async openCreateEvent(): Promise<void> {
    if (!this.data.canCreateEvent) {
      return;
    }
    if (this.data.eventPlayers.length === 0) {
      await this.loadRoster();
    }
    await this.ensureEventGrouping();
    this.setData({ editingEvent: null, editingVersion: 0, eventError: '', eventFormOpen: true });
  },

  async openEditEvent(event: WechatMiniprogram.BaseEvent): Promise<void> {
    const id = Number(event.currentTarget.dataset.id);
    const target = this.data.rawEvents.find((item) => item.id === id);
    if (!target) {
      return;
    }
    const detail = this.data.detail;
    if (!detail) {
      return;
    }
    if (!this.eventGate(detail)(target, Date.now())) {
      return;
    }
    await this.ensureEventGrouping();
    this.setData({
      editingEvent: target,
      editingVersion: target.version,
      eventError: '',
      eventFormOpen: true,
    });
  },

  async ensureEventGrouping(): Promise<void> {
    if (!this.data.canViewGrouping) {
      return;
    }
    if (!this.data.grouping) {
      await this.loadGrouping();
    }
    this.setData({ eventGrouping: this.data.grouping });
  },

  closeEventForm() {
    this.setData({ eventFormOpen: false, eventError: '' });
  },

  async onEventSave(event: WechatMiniprogram.CustomEvent): Promise<void> {
    const { payload, eventId, version } = event.detail as {
      payload: EventCreate;
      eventId: number | null;
      version: number | null;
    };
    if (this.data.eventBusy) {
      return;
    }
    this.setData({ eventBusy: true, eventError: '' });
    try {
      const outcome = await actions.saveEvent({
        matchId: this.data.id,
        payload,
        eventId,
        version,
      });
      if (!outcome.ok) {
        this.setData({ eventError: outcome.error });
      }
      await this.applyWriteOutcome(outcome);
    } finally {
      this.setData({ eventBusy: false });
    }
  },

  async onDeleteEvent(event: WechatMiniprogram.BaseEvent): Promise<void> {
    const id = Number(event.currentTarget.dataset.id);
    const target = this.data.rawEvents.find((item) => item.id === id);
    const detail = this.data.detail;
    if (!target || !detail || this.data.eventBusy) {
      return;
    }
    if (!this.eventDeleteGate()) {
      return;
    }
    const confirmed = await confirmDialog(
      '删除事件',
      '删除后时间线与推导比分不再计入，原记录仍可追溯。',
    );
    if (!confirmed) {
      return;
    }
    this.setData({ eventBusy: true });
    try {
      const outcome = await actions.deleteEvent(target);
      if (!outcome.ok) {
        toast(outcome.error);
        await this.load(true);
        return;
      }
      await this.applyWriteOutcome(outcome);
    } finally {
      this.setData({ eventBusy: false });
    }
  },

  retryEvents() {
    void this.loadEvents();
  },

  beginLineupSide(side: number): void {
    this.lineupSideState(side).error = '';
    this.setData({ lineupSide: side, lineupLoading: true, lineupError: '' });
  },

  showLineup(side: number, view: LineupView): void {
    const state = this.lineupSideState(side);
    state.view = view;
    state.error = '';
    this.setData({
      lineupSide: side,
      lineupRaw: view,
      lineup: this.buildLineupFor(view, this.lineupEvents()),
      lineupLoading: false,
      lineupError: '',
    });
  },

  // 阵容按侧别独立缓存/去重且与当前展示侧解耦，单 key guardedLoads 会互相作废，故在此自管代次。
  async loadLineup(side: number, options: { silent?: boolean } = {}): Promise<void> {
    const detail = this.data.detail;
    if (!detail || !this.data.canViewLineup) {
      return;
    }
    const state = this.lineupSideState(side);
    if (state.loading) {
      return;
    }
    const pageSeq = this.data.seq;
    state.loading = true;
    state.sideSeq += 1;
    const sideSeq = state.sideSeq;
    const silent = options.silent === true || (side === this.data.lineupSide && state.view !== null);
    if (!silent) {
      this.beginLineupSide(side);
    }
    try {
      const view = await fetchLineup(this.data.id, side);
      if (pageSeq !== this.data.seq || state.sideSeq !== sideSeq) {
        return;
      }
      state.view = view;
      if (side === this.data.lineupSide) {
        this.showLineup(side, view);
      }
    } catch (error) {
      if (pageSeq !== this.data.seq || state.sideSeq !== sideSeq) {
        return;
      }
      if (side === this.data.lineupSide) {
        if (silent) {
          toast(errorMessage(error, '刷新失败，请稍后重试'));
        } else {
          const message = errorMessage(error, '阵容加载失败，请稍后重试');
          state.view = null;
          state.error = message;
          this.setData({
            lineup: null,
            lineupRaw: null,
            lineupLoading: false,
            lineupError: message,
          });
        }
      }
    } finally {
      if (pageSeq === this.data.seq && state.sideSeq === sideSeq) {
        state.loading = false;
        if (side === this.data.lineupSide && this.data.lineupLoading) {
          this.setData({ lineupLoading: false });
        }
      }
    }
  },

  switchLineupSide(event: WechatMiniprogram.BaseEvent) {
    const side = Number(event.currentTarget.dataset.side);
    if (side === this.data.lineupSide) {
      return;
    }
    const state = this.lineupSideState(side);
    if (state.view) {
      this.showLineup(side, state.view);
      return;
    }
    if (state.loading) {
      this.beginLineupSide(side);
      return;
    }
    void this.loadLineup(side);
  },

  async loadGrouping(): Promise<void> {
    const detail = this.data.detail;
    if (!detail || !this.data.canViewGrouping) {
      return;
    }
    await this.guardedLoads().run({
      key: 'grouping',
      errorText: '分组加载失败，请稍后重试',
      fallback: { grouping: null, ...groupingStateOf(null, detail) },
      fetch: () => fetchGrouping(this.data.id),
      map: (view) => {
        const groupingBoard = buildGroupingBoard(
          view,
          detail,
          this.data.guestsResolved ? guestIdsOf(this.data.roster) : null,
        );
        return { grouping: view, ...groupingStateOf(groupingBoard, detail) };
      },
    });
  },

  retryLineup() {
    void this.loadLineup(this.data.lineupSide);
  },

  retryGrouping() {
    void this.loadGrouping();
  },

  retryRoster() {
    void this.loadRoster();
  },

  /** 名单/阵容/分组成员点击进入 MP20 球员个人比赛数据页，携带本场赛季；外挂不进入公开球员页。 */
  onPlayerTap(event: WechatMiniprogram.BaseEvent) {
    const id = positiveId(event.currentTarget.dataset.id);
    if (id === null || !this.data.guestsResolved || guestIdsOf(this.data.roster).has(id)) {
      return;
    }
    const season = seasonYear(this.data.detail?.season, currentSeason());
    void wx.navigateTo({ url: playerMatchesUrl(id, season) });
  },

  openInvite() {
    if (!this.data.canInvite) {
      return;
    }
    openInviteSheet(this);
  },

  /** MP04 头部「照片」：有相册按比赛过滤进入 MP14，无相册自动建默认相册后进入详情。 */
  async openPhotos(): Promise<void> {
    const detail = this.data.detail;
    if (!detail || !this.data.canViewContent || this.data.photoBusy) {
      return;
    }
    this.setData({ photoBusy: true });
    try {
      await openRelatedAlbum({ match: detail });
    } catch (error) {
      toast(errorMessage(error, '相册打开失败，请稍后重试'));
    } finally {
      this.setData({ photoBusy: false });
    }
  },

  closeInvite() {
    closeInviteSheet(this);
  },

  /** 创建比赛邀请；token 只返回一次，保存在页面内供微信分享使用。 */
  async submitInvite(event: WechatMiniprogram.CustomEvent): Promise<void> {
    await submitInviteSheet(
      this,
      event,
      (payload) => createMatchInvite(this.data.id, payload),
      '创建邀请失败，请稍后重试',
      (created) => {
        this.setData({ shareCoverReady: false });
        void this.prepareShareCover(created);
      },
    );
  },

  /** 按当前比赛生成 5:4 分享封面；失败回退站点静态 HTTPS 品牌图，分享按钮随后恢复可用。 */
  async prepareShareCover(created: InviteCreated): Promise<void> {
    const detail = this.data.detail;
    if (!detail) {
      this.setData({ shareCoverPath: SHARE_COVER_FALLBACK, shareCoverReady: true });
      return;
    }
    // 封面用独立 key：主加载 reload 的 invalidate 不波及在途封面（仅 onUnload dispose 才作废）。
    await this.guardedLoads().run<string>({
      key: 'cover',
      errorText: '分享封面生成失败',
      fetch: () =>
        generateShareCover(
          '#invite-cover',
          (canvas) => renderShareCover(canvas, buildShareCoverData(detail, created)),
          SHARE_COVER_FALLBACK,
        ),
      map: (path) => ({ shareCoverPath: path, shareCoverReady: true }),
    });
  },

  matchTitle(): string {
    return this.data.detail?.title ?? '比赛';
  },

  shareImage(): string {
    return this.data.shareCoverReady ? this.data.shareCoverPath : SHARE_COVER_FALLBACK;
  },

  detailShare(): ShareTarget {
    const title = `${this.matchTitle()} · 云河FC`;
    if (this.data.notFound || this.data.id <= 0) {
      return { title, path: PAGE_PATHS.home, query: '' };
    }
    return {
      title,
      path: matchDetailUrl(this.data.id),
      query: encodeShareQuery({ id: this.data.id }),
    };
  },

  /** 详情分享封面由后端按当前比赛信息生成（SHR-01）；无效比赛返回 null 走兜底。 */
  shareCoverUrl(ratio: ShareCoverRatio): string | null {
    if (this.data.notFound || this.data.id <= 0) {
      return null;
    }
    return matchShareCoverUrl(this.data.id, ratio);
  },

  onShareAppMessage(
    options?: WechatMiniprogram.Page.IShareAppMessageOption,
  ): WechatMiniprogram.Page.ICustomShareContent {
    // 页面内「分享比赛」按钮仍分享比赛邀请；右上角转发菜单分享比赛详情页本身。
    if (options?.from === 'button') {
      return shareToFriend({
        title: `${this.matchTitle()} · 比赛邀请`,
        path: inviteLandingPath(this.data.inviteCreated?.token ?? ''),
        imageUrl: this.shareImage(),
      });
    }
    return friendShareOf(this.detailShare(), this.shareCoverUrl('5x4'));
  },

  onShareTimeline(): WechatMiniprogram.Page.ICustomTimelineContent {
    return timelineShareOf(
      this.detailShare(),
      this.shareCoverUrl('1x1') ?? MATCH_TIMELINE_COVER,
    );
  },

  goLogin() {
    void wx.navigateTo({ url: '/pages/login/index' });
  },

  goBack() {
    const pages = getCurrentPages();
    if (pages.length > 1) {
      void wx.navigateBack();
      return;
    }
    void wx.switchTab({ url: '/pages/schedule/index' });
  },

  goHome() {
    void wx.switchTab({ url: '/pages/home/index' });
  },

  /** 分组卡片「查看分组规则」入口：进入 MP23 公开只读说明页。 */
  goGroupingRules() {
    void wx.navigateTo({ url: PAGE_PATHS.groupingRules });
  },
});
