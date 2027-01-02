<script setup lang="ts">
import {
  ERROR_CODES,
  isApiError,
  newIdempotencyKey,
  resolveWriteConflict,
} from '@yunhefc/api-client';
import type { QueryParams } from '@yunhefc/api-client';
import {
  ATTENDANCE_VIEW_ANY,
  EVENT_CREATE_OWN,
  EVENT_DELETE_ANY,
  EVENT_EDIT_ANY,
  EVENT_EDIT_OWN,
  GROUPING_VIEW_ANY,
  INVITE_CREATE_MATCH,
  INVITE_MANAGE_ANY,
  LINEUP_VIEW_ANY,
  MATCH_EDIT_ANY,
  MATCH_STATUS_ANY,
  REGISTRATION_CREATE_OWN,
  REGISTRATION_REMOVE_ANY,
  hasPermission,
} from '@yunhefc/permissions';
import type {
  Attendance,
  AttendanceRow,
  CancellationResult,
  DerivedScore,
  EventCreate,
  EventHalf,
  EventTeam,
  EventTimeline,
  EventType,
  EventUpdate,
  GroupedPlayer,
  GroupingTeam,
  GroupingView,
  InviteCreated,
  LineupPlayerMarkers,
  LineupSide,
  LineupView,
  MatchAdmin,
  MatchDetail,
  MatchEvent,
  MatchStatus,
  MatchStatusUpdate,
  MyMatchRegistration,
  Page,
  Registration,
  RegistrationRow,
} from '@yunhefc/shared';
import {
  attendanceSourceText,
  ATTENDANCE_STATUS_TEXT,
  EVENT_TYPE_TEXT,
  MATCH_STATUS_CANCELLED,
  MATCH_STATUS_POSTPONED,
  REGISTRATION_STATUS,
  REGISTRATION_STATUS_TEXT,
  checkInWindowState,
  eventEditWindowOpen,
  eventEntryOpen,
  eventHalfText,
  eventTeamRoster,
  eventTypeText,
  formatDateTime,
  formatDateWithYear,
  formatTimeRange,
  groupingStrategyText,
  groupingTeamName,
  savedGroupingOf,
  isInternalMatchType,
  isOpponentLineupSide,
  lineupEventMarkers,
  matchStatusText,
  matchStatusTone,
  matchTypeText,
  positionText,
  seasonMatchText,
} from '@yunhefc/shared';
import { Button, Empty, Loading, Popup, Tag, showToast } from 'vant';
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { RouterLink, useRoute, useRouter } from 'vue-router';

import { api } from '../api/client';
import SkillStars from '../components/SkillStars.vue';
import { adminUrl, openAdmin } from '../features/admin-handoff/admin-handoff';
import { isPending } from '../features/auth/user-status';
import { confirmAction } from '../features/common/confirm';
import { usePhotoEntry } from '../features/content/usePhotoEntry';
import EventCard from '../features/match-detail/EventCard.vue';
import LineupMarkers from '../features/match-detail/LineupMarkers.vue';
import { eventDeleteAllowed, eventEditAllowed } from '../features/match-detail/event-edit';
import { groupingFillRows, groupingSideRefs } from '../features/match-detail/grouping';
import InviteDialog from '../features/invite/InviteDialog.vue';
import { type InvitePayload } from '../features/invite/invite';
import { useInviteDialog } from '../features/invite/use-invite-dialog';
import { cancelState, promotionText, signupState } from '../features/match-detail/registration';
import {
  matchPlayerLinkProps,
  type MatchPlayerLinkProps,
} from '../features/match-detail/player-link';
import RosterList from '../features/match-detail/RosterList.vue';
import {
  buildRoster,
  emptyRoster,
  guestPlayerIdSet,
  rosterDiff,
  rosterSnapshot,
  type RosterSections,
  type RosterSnapshot,
} from '../features/match-detail/roster';
import { statusOptions } from '../features/match-detail/status-options';
import StatusChangeDialog, {
  type StatusDialogMode,
  type StatusDialogPayload,
} from '../features/match-detail/StatusChangeDialog.vue';
import {
  queuePercent,
  resolveDisplayedScore,
  resultTone,
  scoreText,
  winnerSide,
} from '../features/matches/presentation';
import { toBrowserPath } from '../router';
import { useSessionStore } from '../stores/session';
import { hasSessionHint } from '../stores/session-hint';

const route = useRoute();
const router = useRouter();
const session = useSessionStore();
const matchId = Number(route.params.id);

type TabName = 'overview' | 'events' | 'grouping' | 'lineup';

const activeTab = ref<TabName>('overview');
const match = ref<MatchDetail | null>(null);
const registration = ref<Registration | null>(null);
const attendance = ref<Attendance | null>(null);
const loading = ref(true);
const error = ref('');
const checkInLoading = ref(false);
const actionError = ref('');
const actionMessage = ref('');
const refreshError = ref('');
const now = ref(Date.now());
let requestSeq = 0;
let nowTimer: ReturnType<typeof setInterval> | null = null;

const overviewRoster = ref<RosterSections>(emptyRoster());
const overviewRosterLoading = ref(false);
const overviewRosterError = ref('');
const overviewAttendanceError = ref('');
/** 完整名单已成功加载才可排除外挂；未知时阵容/分组不生成球员链接。 */
const guestIdsResolved = ref(false);
const rosterDiffText = ref('');

const signingUp = ref(false);
const cancelling = ref(false);

const {
  open: inviteOpen,
  submitting: inviteSubmitting,
  result: inviteResult,
  error: inviteError,
  openDialog: openInvite,
  closeDialog: closeInvite,
  submit: submitInvitePayload,
  copy: copyInvite,
} = useInviteDialog();

const statusBusy = ref(false);
const statusActionError = ref('');
const statusDialogOpen = ref(false);
const statusDialogMode = ref<StatusDialogMode>('postpone');
const statusInitialStart = ref('');
const statusInitialEnd = ref('');
const statusSubmitting = ref(false);
const statusError = ref('');

const events = ref<MatchEvent[]>([]);
const eventsLoading = ref(false);
const eventsError = ref('');
const eventDerived = ref<DerivedScore | null>(null);
const roster = ref<RegistrationRow[]>([]);

const eventModalOpen = ref(false);
const editingEvent = ref<MatchEvent | null>(null);
const eventFormError = ref('');
const selectorError = ref('');
const eventSubmitting = ref(false);
const deletingEventId = ref<number | null>(null);

const grouping = ref<GroupingView | null>(null);
const groupingLoading = ref(false);
const groupingError = ref('');
const groupingTeams: GroupingTeam[] = ['A', 'B'];

interface LineupSideState {
  view: LineupView | null;
  loading: boolean;
  error: string;
  sideSeq: number;
}
const lineupStates = reactive<Record<LineupSide, LineupSideState>>({
  0: { view: null, loading: false, error: '', sideSeq: 0 },
  1: { view: null, loading: false, error: '', sideSeq: 0 },
});
const lineupSide = ref<LineupSide>(0);
const lineup = computed<LineupView | null>(() => lineupStates[lineupSide.value].view);
const lineupLoading = computed(() => lineupStates[lineupSide.value].loading);
const lineupError = computed(() => lineupStates[lineupSide.value].error);
const form = reactive({
  type: 0 as EventType,
  team: 0 as EventTeam,
  playerId: null as number | null,
  assistPlayerId: null as number | null,
  inPlayerId: null as number | null,
  outPlayerId: null as number | null,
  minute: null as number | null,
  half: 0 as EventHalf,
  penalty: false,
});

const pending = computed(() => isPending(session.user?.status ?? -1));
const isCancelled = computed(() => match.value?.status === MATCH_STATUS_CANCELLED);
const isPostponed = computed(() => match.value?.status === MATCH_STATUS_POSTPONED);
const checkInClosed = computed(() => isCancelled.value || isPostponed.value);
const windowState = computed(() =>
  match.value ? checkInWindowState(match.value, now.value) : 'after',
);
const canViewFullRoster = computed(
  () =>
    session.isAuthenticated &&
    !pending.value &&
    hasPermission(session.permissions, ATTENDANCE_VIEW_ANY),
);
const canManageRegistrations = computed(() =>
  hasPermission(session.permissions, REGISTRATION_REMOVE_ANY),
);
const canChangeStatus = computed(
  () => session.isAuthenticated && hasPermission(session.permissions, MATCH_STATUS_ANY),
);
/** 头部「照片」入口：仅登录的正式球员与管理员可见。 */
const {
  canViewContent,
  busy: photoEntryBusy,
  openPhotos,
} = usePhotoEntry(
  computed(() => (match.value ? { match: match.value } : null)),
  (message) => {
    actionError.value = message;
  },
);
const removalAllowed = computed(() => {
  const status = match.value?.status;
  return status === 0 || status === 1 || status === 2 || status === 3 || status === 5;
});
const hasActiveRegistration = computed(
  () =>
    registration.value?.status === REGISTRATION_STATUS.CONFIRMED ||
    registration.value?.status === REGISTRATION_STATUS.WAITLISTED,
);
const canInvite = computed(() => {
  if (!match.value || !session.isAuthenticated || pending.value || checkInClosed.value) {
    return false;
  }
  if (!hasPermission(session.permissions, INVITE_CREATE_MATCH)) {
    return false;
  }
  if (hasPermission(session.permissions, INVITE_MANAGE_ANY)) {
    return true;
  }
  return (
    session.player?.type === 1 &&
    registration.value?.type === 1 &&
    registration.value.status === REGISTRATION_STATUS.CONFIRMED
  );
});
const signup = computed(() => {
  const current = match.value;
  if (!current) {
    return null;
  }
  return signupState({
    authenticated: session.isAuthenticated,
    pending: pending.value,
    playerType: session.player?.type ?? null,
    matchStatus: current.status,
    now: now.value,
    signupDeadline: current.signupDeadline,
    queue: current,
    myRegistration: registration.value,
    canSignup: hasPermission(session.permissions, REGISTRATION_CREATE_OWN),
  });
});
const cancel = computed(() => {
  const current = match.value;
  if (!current) {
    return null;
  }
  return cancelState({
    authenticated: session.isAuthenticated,
    pending: pending.value,
    matchStatus: current.status,
    cancelLock: current.cancelLock,
    myRegistration: registration.value,
    now: now.value,
  });
});
const statusOptionList = computed(() =>
  match.value
    ? statusOptions({
        currentStatus: match.value.status,
        canEditAny: hasPermission(session.permissions, MATCH_EDIT_ANY),
      })
    : [],
);
const myRegistrationStatusText = computed(() => {
  if (!registration.value) {
    return '';
  }
  return isCancelled.value
    ? '已作废'
    : (REGISTRATION_STATUS_TEXT[registration.value.status] ?? registration.value.statusLabel ?? '');
});
const registrationTone = computed(() => {
  if (!registration.value) {
    return 'muted';
  }
  if (isCancelled.value) {
    return 'closed';
  }
  if (registration.value.status === 0) {
    return 'open';
  }
  if (registration.value.status === 1) {
    return 'postponed';
  }
  return 'muted';
});
const heroWinner = computed(() => {
  const current = match.value;
  return current ? winnerSide({ ...current, ...displayedScore.value }) : null;
});
const ordinalLabel = computed(() => seasonMatchText(match.value));
const confirmed = computed(() => registration.value?.status === 0);
const canCheckIn = computed(
  () => confirmed.value && !checkInClosed.value && windowState.value === 'open',
);
const checkInHint = computed(() => {
  if (!confirmed.value) {
    return '仅确认报名的球员可以签到';
  }
  if (windowState.value === 'before') {
    return '签到未开始：比赛当天 00:00 开放';
  }
  if (windowState.value === 'after') {
    return '签到已结束：比赛当天 23:59 截止';
  }
  return '签到窗口开放中：比赛当天 00:00 起（不早于报名截止与锁定），至当天 23:59';
});
const loginTarget = computed(() => ({
  name: 'login',
  query: { redirect: toBrowserPath(route.fullPath) },
}));

const isEventAdmin = computed(() => hasPermission(session.permissions, EVENT_EDIT_ANY));
const hasEventCreate = computed(
  () =>
    hasPermission(session.permissions, EVENT_CREATE_OWN) ||
    hasPermission(session.permissions, EVENT_EDIT_ANY),
);
const eventEntryAllowed = computed(
  () =>
    Boolean(match.value) &&
    !checkInClosed.value &&
    eventEntryOpen(match.value?.status) &&
    hasEventCreate.value,
);
const playerWindowOpen = computed(() => {
  const current = match.value;
  return current !== null && eventEditWindowOpen(current.endAt);
});
const canCreateEvent = computed(
  () => eventEntryAllowed.value && (isEventAdmin.value || playerWindowOpen.value),
);
const eventDisabledReason = computed(() => {
  if (!match.value || hasEventCreate.value === false || isEventAdmin.value) {
    return '';
  }
  if (!eventEntryOpen(match.value.status)) {
    return checkInClosed.value
      ? '已取消/已延期的比赛不可录入事件'
      : '仅进行中或已结束的比赛可录入事件';
  }
  if (!playerWindowOpen.value) {
    return '已超过赛后 24 小时可编辑窗口';
  }
  return '';
});
const internalMatch = computed(() => isInternalMatchType(match.value?.type));
const teamLocked = computed(() => !isEventAdmin.value && !internalMatch.value);
const canViewGrouping = computed(
  () =>
    internalMatch.value &&
    session.isAuthenticated &&
    hasPermission(session.permissions, GROUPING_VIEW_ANY),
);
/** 仅已保存分组对 C 端可见；草稿与空分组按未生成处理。 */
const visibleGrouping = computed(() => savedGroupingOf(grouping.value));
const groupingPositionBuckets = [
  { key: 0, label: positionText(0) },
  { key: 1, label: positionText(1) },
  { key: 2, label: positionText(2) },
  { key: 3, label: positionText(3) },
  { key: -1, label: '位置未知' },
];

function groupingPositionInBucket(position: number, bucket: number): boolean {
  return bucket === -1 ? position < 0 || position > 3 : position === bucket;
}

const groupingPositionRows = computed(() =>
  groupingPositionBuckets.map((bucket) => ({
    position: bucket.key,
    label: bucket.label,
    a:
      visibleGrouping.value?.teams.A.filter((player) =>
        groupingPositionInBucket(player.position, bucket.key),
      ).length ?? 0,
    b:
      visibleGrouping.value?.teams.B.filter((player) =>
        groupingPositionInBucket(player.position, bucket.key),
      ).length ?? 0,
  })),
);
const displayedScore = computed(() =>
  resolveDisplayedScore(match.value, eventDerived.value ?? match.value?.derivedScore ?? null),
);
const showAdminLink = computed(() => session.isAuthenticated && isEventAdmin.value);
const adminEventsUrl = computed(() => adminUrl({ path: '/events', query: { match: matchId } }));
const adminGroupingUrl = computed(() => adminUrl({ path: '/grouping', query: { match: matchId } }));
const adminRegistrationsUrl = computed(() =>
  adminUrl({ path: '/registrations', query: { match: matchId } }),
);
const rosterAdminUrl = computed(() =>
  canManageRegistrations.value && removalAllowed.value ? adminRegistrationsUrl.value : null,
);

function openAdminTarget(path: string): void {
  void openAdmin({ path, query: { match: matchId } });
}

function openRosterAdmin(): void {
  if (!rosterAdminUrl.value) {
    return;
  }
  saveRosterSnapshot();
  void openAdmin({ path: '/registrations', query: { match: matchId } });
}
const goalCount = computed(() => events.value.filter((event) => event.type === 0).length);
const cardCount = computed(
  () => events.value.filter((event) => event.type === 3 || event.type === 4).length,
);
const substitutionCount = computed(() => events.value.filter((event) => event.type === 2).length);

const allowedTypes = computed<EventType[]>(() =>
  isEventAdmin.value ? [0, 1, 2, 3, 4] : [0, 1, 3, 4],
);
const rosterPlayers = computed(() =>
  roster.value
    .map((row) => row.player)
    .filter((player, index, all) => all.findIndex((item) => item.id === player.id) === index),
);
const ownPlayerId = computed(() => session.player?.id ?? null);
const eventTeamPlayers = computed(() =>
  eventTeamRoster({
    match: match.value,
    team: form.team,
    confirmed: rosterPlayers.value,
    grouping: grouping.value,
  }),
);
const playerOptions = computed(() => {
  if (teamLocked.value) {
    return eventTeamPlayers.value.filter((player) => player.id === ownPlayerId.value);
  }
  return eventTeamPlayers.value;
});

watch(
  () => form.team,
  () => {
    if (!eventModalOpen.value) {
      return;
    }
    const ids = new Set(eventTeamPlayers.value.map((player) => player.id));
    if (form.playerId !== null && !ids.has(form.playerId)) {
      form.playerId = null;
    }
    if (form.assistPlayerId !== null && !ids.has(form.assistPlayerId)) {
      form.assistPlayerId = null;
    }
    if (form.inPlayerId !== null && !ids.has(form.inPlayerId)) {
      form.inPlayerId = null;
    }
    if (form.outPlayerId !== null && !ids.has(form.outPlayerId)) {
      form.outPlayerId = null;
    }
  },
);

function displayedScoreText(): string {
  return displayedScore.value ? scoreText(displayedScore.value) : 'VS';
}

function teamName(team: EventTeam): string {
  if (!match.value) {
    return team === 0 ? '主队' : '客队';
  }
  return team === 0 ? match.value.homeTeamName : match.value.awayTeamName;
}

function eventTime(event: MatchEvent): string {
  return `${eventHalfText(event.half)} ${event.minute}'`;
}

function eventDetail(event: MatchEvent): string {
  if (event.type === 2) {
    return `${event.inPlayer?.name ?? '—'} 换上 · ${event.outPlayer?.name ?? '—'} 换下`;
  }
  const parts = [event.player?.name ?? '—'];
  if (event.assistPlayer) {
    parts.push(`助攻 ${event.assistPlayer.name}`);
  }
  if (event.penalty) {
    parts.push('点球');
  }
  return parts.join(' · ');
}

function canEditEvent(event: MatchEvent): boolean {
  if (!match.value) {
    return false;
  }
  return eventEditAllowed(event, {
    closed: checkInClosed.value,
    hasEditAny: isEventAdmin.value,
    hasEditOwn: hasPermission(session.permissions, EVENT_EDIT_OWN),
    ownPlayerId: ownPlayerId.value,
    windowOpen: playerWindowOpen.value,
  });
}

function canDeleteEvent(): boolean {
  if (!match.value) {
    return false;
  }
  return eventDeleteAllowed({
    closed: checkInClosed.value,
    hasDeleteAny: hasPermission(session.permissions, EVENT_DELETE_ANY),
  });
}

async function load(silent = false): Promise<void> {
  const seq = ++requestSeq;
  if (!silent) {
    loading.value = true;
    error.value = '';
    actionError.value = '';
    actionMessage.value = '';
    refreshError.value = '';
    rosterDiffText.value = '';
  }
  now.value = Date.now();
  try {
    if (!Number.isFinite(matchId) || matchId <= 0) {
      await router.replace('/404');
      return;
    }
    if (!session.loaded && hasSessionHint()) {
      await session.ensureLoaded().catch(() => undefined);
    }
    const detail = await api.get<MatchDetail>(`/matches/${matchId}`);
    if (seq !== requestSeq) {
      return;
    }
    match.value = detail;
    if (session.isAuthenticated && !pending.value) {
      const mine = await api.get<MyMatchRegistration>(`/matches/${matchId}/registrations/me`);
      if (seq !== requestSeq) {
        return;
      }
      registration.value = mine.registration ?? null;
      attendance.value = mine.attendance ?? null;
    } else {
      registration.value = detail.myRegistration ?? null;
      attendance.value = null;
    }
    error.value = '';
    refreshError.value = '';
    loading.value = false;
    void loadOverviewRoster(seq);
    if (!silent) {
      void loadEvents();
    }
    if (activeTab.value === 'lineup') {
      const state = lineupStates[lineupSide.value];
      if (!state.view && !state.loading) {
        void loadLineup(lineupSide.value);
      }
    }
  } catch (caught) {
    if (seq !== requestSeq) {
      return;
    }
    if (isApiError(caught) && caught.code === ERROR_CODES.NOT_FOUND) {
      await router.replace('/404');
      return;
    }
    const message = isApiError(caught) ? caught.message : '加载失败，请稍后重试';
    if (silent && match.value) {
      refreshError.value = message;
    } else {
      error.value = message;
      match.value = null;
    }
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

async function fetchAllPages<T>(path: string, query: QueryParams): Promise<T[]> {
  const first = await api.get<Page<T>>(path, {
    query: { ...query, page: 1, pageSize: 100 },
  });
  const items = [...first.items];
  for (let page = 2; page <= first.totalPages; page += 1) {
    const next = await api.get<Page<T>>(path, {
      query: { ...query, page, pageSize: 100 },
    });
    items.push(...next.items);
  }
  return items;
}

function ownRosterPlayer() {
  const player = session.player;
  if (!player) {
    return null;
  }
  return {
    id: player.id,
    name: player.name,
    jersey: player.jersey,
    position: player.position,
    positionLabel: player.positionLabel,
    skill: player.skill,
  };
}

/** 无 attendance:view:any（待审核或自定义只读角色）：只用 REG-04 构造本人单行名单。 */
function ownRoster(): RosterSections {
  const mine = registration.value;
  const player = ownRosterPlayer();
  if (!mine || !player) {
    return emptyRoster();
  }
  const row: RegistrationRow = {
    id: mine.id,
    player,
    type: mine.type,
    typeLabel: mine.typeLabel,
    status: mine.status,
    statusLabel: mine.statusLabel,
    registeredAt: mine.registeredAt,
    cancelledAt: mine.cancelledAt,
  };
  const attendanceRows: AttendanceRow[] = attendance.value
    ? [
        {
          id: attendance.value.id,
          player,
          status: attendance.value.status,
          statusLabel: attendance.value.statusLabel,
          source: attendance.value.source,
          sourceLabel: attendance.value.sourceLabel,
          recordedAt: attendance.value.recordedAt,
        },
      ]
    : [];
  return buildRoster(
    mine.status === REGISTRATION_STATUS.CONFIRMED ? [row] : [],
    mine.status === REGISTRATION_STATUS.WAITLISTED ? [row] : [],
    attendanceRows,
  );
}

async function loadOverviewRoster(seq: number): Promise<void> {
  overviewRosterLoading.value = true;
  overviewRosterError.value = '';
  overviewAttendanceError.value = '';
  try {
    if (!session.isAuthenticated || pending.value) {
      overviewRoster.value = emptyRoster();
      guestIdsResolved.value = false;
      return;
    }
    if (!canViewFullRoster.value) {
      overviewRoster.value = ownRoster();
      guestIdsResolved.value = false;
      return;
    }
    // 已取消比赛不展示名单，但仍需读取名单识别外挂，避免阵容/分组的球员跳转误链外挂。
    const attendancePromise = isCancelled.value
      ? Promise.resolve([] as AttendanceRow[])
      : fetchAllPages<AttendanceRow>(`/matches/${matchId}/attendance`, {}).catch(
          (caught: unknown) => {
            overviewAttendanceError.value = isApiError(caught)
              ? caught.message
              : '考勤加载失败，名单未显示考勤';
            return [] as AttendanceRow[];
          },
        );
    const [confirmed, waitlist, attendanceRows] = await Promise.all([
      fetchAllPages<RegistrationRow>(`/matches/${matchId}/registrations`, { status: 0 }),
      fetchAllPages<RegistrationRow>(`/matches/${matchId}/registrations`, { status: 1 }),
      attendancePromise,
    ]);
    if (seq !== requestSeq) {
      return;
    }
    overviewRoster.value = buildRoster(confirmed, waitlist, attendanceRows);
    guestIdsResolved.value = true;
    compareRosterReturnNotice();
  } catch (caught) {
    if (seq !== requestSeq) {
      return;
    }
    overviewRoster.value = emptyRoster();
    guestIdsResolved.value = false;
    overviewRosterError.value = isApiError(caught) ? caught.message : '名单加载失败，请稍后重试';
  } finally {
    if (seq === requestSeq) {
      overviewRosterLoading.value = false;
    }
  }
}

async function loadEvents(): Promise<void> {
  eventsLoading.value = true;
  eventsError.value = '';
  try {
    const timeline = await api.get<EventTimeline>(`/matches/${matchId}/events`);
    events.value = timeline.items;
    eventDerived.value = timeline.derivedScore ?? null;
  } catch (caught) {
    eventsError.value = isApiError(caught) ? caught.message : '事件加载失败，请稍后重试';
  } finally {
    eventsLoading.value = false;
  }
}

async function loadRoster(): Promise<void> {
  if (!session.isAuthenticated) {
    roster.value = [];
    return;
  }
  try {
    const page = await api.get<Page<RegistrationRow>>(
      `/matches/${matchId}/registrations?status=0&pageSize=100`,
    );
    roster.value = page.items;
  } catch {
    // REG-05 需要 attendance:view:any；权限异常时至少保留本人，避免弹窗无球员可选。
    const player = session.player;
    roster.value =
      registration.value?.status === 0 && player
        ? [
            {
              id: registration.value.id,
              player: {
                id: player.id,
                name: player.name,
                jersey: player.jersey,
                position: player.position,
                positionLabel: player.positionLabel,
                skill: player.skill,
              },
              type: registration.value.type,
              status: registration.value.status,
              registeredAt: registration.value.registeredAt,
            },
          ]
        : [];
  }
}

async function checkIn(): Promise<void> {
  if (!canCheckIn.value || checkInLoading.value) {
    return;
  }
  checkInLoading.value = true;
  actionError.value = '';
  actionMessage.value = '';
  try {
    const result = await api.post<{ attendance: Attendance }>(
      `/matches/${matchId}/check-in`,
      undefined,
      { idempotencyKey: newIdempotencyKey() },
    );
    attendance.value = result.attendance;
    actionMessage.value = '签到成功';
    await load(true);
  } catch (caught) {
    actionError.value = isApiError(caught) ? caught.message : '签到失败，请稍后重试';
  } finally {
    checkInLoading.value = false;
  }
}

async function signupNow(): Promise<void> {
  const state = signup.value;
  if (!match.value || signingUp.value || !state || state.action !== 'signup' || state.disabled) {
    return;
  }
  signingUp.value = true;
  actionError.value = '';
  actionMessage.value = '';
  try {
    await api.post<unknown>(`/matches/${matchId}/registrations`, undefined, {
      idempotencyKey: newIdempotencyKey(),
    });
    await load(true);
  } catch (caught) {
    actionError.value = isApiError(caught) ? caught.message : '报名失败，请稍后重试';
    await resolveWriteConflict(caught, 'match', () => load(true));
  } finally {
    signingUp.value = false;
  }
}

async function cancelNow(): Promise<void> {
  const state = cancel.value;
  if (!match.value || cancelling.value || !state || !state.visible || state.disabled) {
    return;
  }
  const cancelledStatus = registration.value?.status ?? null;
  const fallbackName = overviewRoster.value.formalWaitlist[0]?.row.player.name ?? null;
  cancelling.value = true;
  actionError.value = '';
  actionMessage.value = '';
  try {
    const result = await api.delete<CancellationResult>(
      `/matches/${matchId}/registrations/me`,
      undefined,
      { idempotencyKey: newIdempotencyKey() },
    );
    await load(true);
    let promotedName = result.promotedPlayerId ? rosterPlayerName(result.promotedPlayerId) : null;
    if (result.promotedPlayerId && !promotedName) {
      await loadOverviewRoster(requestSeq);
      promotedName = rosterPlayerName(result.promotedPlayerId);
    }
    actionMessage.value = promotionText(result, promotedName ?? fallbackName, cancelledStatus);
  } catch (caught) {
    actionError.value = isApiError(caught) ? caught.message : '取消报名失败，请稍后重试';
    await resolveWriteConflict(caught, 'match', () => load(true));
  } finally {
    cancelling.value = false;
  }
}

function rosterPlayerName(playerId: number): string | null {
  const entries = [
    ...overviewRoster.value.formalConfirmed,
    ...overviewRoster.value.formalWaitlist,
    ...overviewRoster.value.guestConfirmed,
  ];
  return entries.find((entry) => entry.row.player.id === playerId)?.row.player.name ?? null;
}

function submitInvite(payload: InvitePayload): void {
  void submitInvitePayload(`/matches/${matchId}/invites`, payload);
}

function openStatusDialog(mode: StatusDialogMode): void {
  statusDialogMode.value = mode;
  statusInitialStart.value = match.value?.startAt ?? '';
  statusInitialEnd.value = match.value?.endAt ?? '';
  statusError.value = '';
  statusDialogOpen.value = true;
}

async function changeStatus(target: number): Promise<void> {
  if (!match.value || statusBusy.value) {
    return;
  }
  statusBusy.value = true;
  statusActionError.value = '';
  try {
    const body: MatchStatusUpdate = {
      status: target as MatchStatus,
      version: match.value.version,
      manualStatus: true,
    };
    await api.post<MatchAdmin>(`/matches/${matchId}/status`, body, {
      idempotencyKey: newIdempotencyKey(),
    });
    await load(true);
  } catch (caught) {
    statusActionError.value = isApiError(caught) ? caught.message : '状态修改失败，请稍后重试';
    await resolveWriteConflict(caught, 'match', () => load(true));
  } finally {
    statusBusy.value = false;
  }
}

async function onStatusSelect(event: Event): Promise<void> {
  const select = event.target as HTMLSelectElement;
  const target = Number(select.value);
  if (!match.value) {
    return;
  }
  select.value = String(match.value.status);
  if (!Number.isInteger(target)) {
    return;
  }
  if (target === match.value.status) {
    return;
  }
  if (target === MATCH_STATUS_POSTPONED) {
    openStatusDialog('postpone');
    return;
  }
  if (target === MATCH_STATUS_CANCELLED) {
    openStatusDialog('cancel');
    return;
  }
  await changeStatus(target);
}

async function submitStatusDialog(payload: StatusDialogPayload): Promise<void> {
  if (!match.value || statusSubmitting.value) {
    return;
  }
  statusSubmitting.value = true;
  statusError.value = '';
  const body: MatchStatusUpdate =
    'reason' in payload
      ? {
          status: MATCH_STATUS_CANCELLED,
          version: match.value.version,
          manualStatus: true,
          reason: payload.reason,
        }
      : {
          status: MATCH_STATUS_POSTPONED,
          version: match.value.version,
          manualStatus: true,
          startAt: payload.startAt,
          endAt: payload.endAt,
        };
  try {
    await api.post<MatchAdmin>(`/matches/${matchId}/status`, body, {
      idempotencyKey: newIdempotencyKey(),
    });
    statusDialogOpen.value = false;
    await load(true);
  } catch (caught) {
    statusError.value = isApiError(caught) ? caught.message : '状态修改失败，请稍后重试';
    // 冲突时不关状态对话框：用户可在刷新后的最新数据上重选（load 失败可重试语义不变）。
    await resolveWriteConflict(caught, 'match', () => load(true));
  } finally {
    statusSubmitting.value = false;
  }
}

const ROSTER_SNAPSHOT_PREFIX = 'yunhefc.c.rosterSnapshot.';
const ROSTER_SNAPSHOT_TTL_MS = 15 * 60 * 1000;

function rosterSnapshotKey(): string {
  // 快照按用户隔离，避免退出/切换账号后把全队名单泄露给其它身份。
  return `${ROSTER_SNAPSHOT_PREFIX}${matchId}.${session.user?.id ?? 0}`;
}

function saveRosterSnapshot(): void {
  if (!canViewFullRoster.value || !overviewRoster.value.total) {
    return;
  }
  try {
    sessionStorage.setItem(
      rosterSnapshotKey(),
      JSON.stringify({
        savedAt: Date.now(),
        entries: rosterSnapshot(overviewRoster.value),
      }),
    );
  } catch {
    // 存储不可用时仅失去返回提示，不影响名单浏览。
  }
}

function hasRosterSnapshot(): boolean {
  try {
    return sessionStorage.getItem(rosterSnapshotKey()) !== null;
  } catch {
    return false;
  }
}

function compareRosterReturnNotice(): void {
  if (!canViewFullRoster.value) {
    return;
  }
  let raw: string | null;
  try {
    raw = sessionStorage.getItem(rosterSnapshotKey());
  } catch {
    return;
  }
  if (!raw) {
    return;
  }
  try {
    sessionStorage.removeItem(rosterSnapshotKey());
  } catch {
    // 忽略清理失败。
  }
  try {
    const saved = JSON.parse(raw) as { savedAt?: number; entries?: RosterSnapshot };
    if (!saved.entries || !saved.savedAt || Date.now() - saved.savedAt > ROSTER_SNAPSHOT_TTL_MS) {
      return;
    }
    const diff = rosterDiff(saved.entries, overviewRoster.value);
    // 第二次返回但名单无变化时清空上一次的提示。
    rosterDiffText.value = diff.changed ? diff.text : '';
  } catch {
    // 快照损坏时忽略。
  }
}

function onPageShow(event: PageTransitionEvent): void {
  if (event.persisted) {
    void load(true);
  }
}

function onVisibilityChange(): void {
  if (document.visibilityState === 'visible' && hasRosterSnapshot()) {
    void load(true);
  }
}

function defaultEventTeam(): EventTeam {
  if (!internalMatch.value) {
    return (match.value?.ourSide ?? 0) as EventTeam;
  }
  const saved = savedGroupingOf(grouping.value);
  if (
    !isEventAdmin.value &&
    saved &&
    ownPlayerId.value !== null &&
    saved.teams.B.some((player) => player.playerId === ownPlayerId.value)
  ) {
    return 1;
  }
  return 0;
}

function resetForm(): void {
  form.type = 0;
  form.team = defaultEventTeam();
  form.playerId = teamLocked.value ? ownPlayerId.value : null;
  form.assistPlayerId = null;
  form.inPlayerId = null;
  form.outPlayerId = null;
  form.minute = null;
  form.half = 0;
  form.penalty = false;
  eventFormError.value = '';
  selectorError.value = '';
}

async function openCreate(): Promise<void> {
  if (!canCreateEvent.value) {
    return;
  }
  editingEvent.value = null;
  // 先刷新报名与分组，再重置表单，默认球队才能落到本人所在分组。
  await Promise.all([loadRoster(), canViewGrouping.value ? loadGrouping() : Promise.resolve()]);
  resetForm();
  const onlyPlayer = playerOptions.value.length === 1 ? playerOptions.value[0] : undefined;
  if (!teamLocked.value && form.playerId === null && onlyPlayer) {
    form.playerId = onlyPlayer.id;
  }
  eventModalOpen.value = true;
}

async function openEdit(event: MatchEvent): Promise<void> {
  if (!canEditEvent(event)) {
    return;
  }
  editingEvent.value = event;
  form.type = event.type;
  form.team = event.team;
  form.playerId = event.player?.id ?? null;
  form.assistPlayerId = event.assistPlayer?.id ?? null;
  form.inPlayerId = event.inPlayer?.id ?? null;
  form.outPlayerId = event.outPlayer?.id ?? null;
  form.minute = event.minute;
  form.half = event.half;
  form.penalty = event.penalty;
  eventFormError.value = '';
  selectorError.value = '';
  await Promise.all([loadRoster(), canViewGrouping.value ? loadGrouping() : Promise.resolve()]);
  eventModalOpen.value = true;
}

function eventPayload(): EventCreate {
  const substitution = form.type === 2;
  const goal = form.type === 0;
  return {
    type: form.type,
    team: form.team,
    playerId: substitution ? null : form.playerId,
    assistPlayerId: goal ? form.assistPlayerId : null,
    inPlayerId: substitution ? form.inPlayerId : null,
    outPlayerId: substitution ? form.outPlayerId : null,
    minute: form.minute ?? 0,
    half: form.half,
    penalty: goal ? form.penalty : false,
  };
}

function validateEventForm(): string {
  if (!form.minute || form.minute < 1 || form.minute > 120) {
    return '请填写 1–120 的比赛分钟';
  }
  if (form.type === 2) {
    if (!form.inPlayerId || !form.outPlayerId) {
      return '换人事件必须选择换上和换下球员';
    }
    if (form.inPlayerId === form.outPlayerId) {
      return '换上和换下球员不能相同';
    }
    return '';
  }
  if (!form.playerId) {
    return '请选择球员';
  }
  if (form.type === 0 && form.assistPlayerId === form.playerId) {
    return '助攻球员不能是进球球员本人';
  }
  return '';
}

async function submitEvent(): Promise<void> {
  if (eventSubmitting.value) {
    return;
  }
  const message = validateEventForm();
  if (message) {
    eventFormError.value = message;
    return;
  }
  eventSubmitting.value = true;
  eventFormError.value = '';
  selectorError.value = '';
  try {
    if (editingEvent.value) {
      const update: EventUpdate = {
        ...eventPayload(),
        version: editingEvent.value.version,
      };
      await api.patch(`/events/${editingEvent.value.id}`, update, {
        idempotencyKey: newIdempotencyKey(),
      });
    } else {
      await api.post<{ event: MatchEvent }>(`/matches/${matchId}/events`, eventPayload(), {
        idempotencyKey: newIdempotencyKey(),
      });
    }
    eventModalOpen.value = false;
    activeTab.value = 'events';
    await Promise.all([loadEvents(), load(true)]);
  } catch (caught) {
    if (isApiError(caught) && caught.code === ERROR_CODES.GROUPING_MISMATCH) {
      // 行内提示违规字段与球员，并引导到 B06 重新生成分组。
      selectorError.value = caught.message;
    } else {
      eventFormError.value = isApiError(caught) ? caught.message : '事件保存失败，请稍后重试';
    }
  } finally {
    eventSubmitting.value = false;
  }
}

async function deleteEventNow(event: MatchEvent): Promise<void> {
  if (!canDeleteEvent() || deletingEventId.value !== null) {
    return;
  }
  const confirmed = await confirmAction(
    '删除事件',
    '删除后时间线与推导比分不再计入，原记录仍可追溯。',
    '删除',
  );
  if (!confirmed) {
    return;
  }
  deletingEventId.value = event.id;
  try {
    await api.delete(
      `/events/${event.id}`,
      { version: event.version },
      { idempotencyKey: newIdempotencyKey() },
    );
    showToast('事件已删除');
    await Promise.all([loadEvents(), load(true)]);
  } catch (caught) {
    showToast(isApiError(caught) ? caught.message : '事件删除失败，请稍后重试');
    // 失败后一律刷新，避免他处删除或服务端状态变化留下过期时间线。
    await Promise.all([loadEvents(), load(true)]);
  } finally {
    deletingEventId.value = null;
  }
}

function openEventsTab(): void {
  activeTab.value = 'events';
  if (!events.value.length && !eventsLoading.value) {
    void loadEvents();
  }
}

function groupingTeamLabel(team: GroupingTeam): string {
  return match.value ? groupingTeamName(match.value, team) : `${team} 队`;
}

function groupingTotal(team: GroupingTeam): string {
  const total = (visibleGrouping.value?.teams[team] ?? []).reduce(
    (sum, player) => sum + (player.finalScore ?? 0),
    0,
  );
  return total.toFixed(2);
}

interface GroupingRowView {
  player: GroupedPlayer;
  label: string;
  linkProps: MatchPlayerLinkProps;
}

function groupingRows(team: GroupingTeam, position: number): GroupingRowView[] {
  return (visibleGrouping.value?.teams[team] ?? [])
    .filter((player) => groupingPositionInBucket(player.position, position))
    .map((player) => ({
      player,
      label: groupingPlayerLabel(player),
      linkProps: playerLinkProps({ id: player.playerId, name: player.name }),
    }));
}

function groupingPlayerLabel(player: GroupedPlayer): string {
  const jersey = player.jersey === null || player.jersey === undefined ? '' : ` #${player.jersey}`;
  return `${player.name}${jersey} · ${positionText(player.position)}`;
}

async function loadGrouping(): Promise<void> {
  if (!canViewGrouping.value) {
    return;
  }
  groupingLoading.value = true;
  groupingError.value = '';
  try {
    grouping.value = await api.get<GroupingView>(`/matches/${matchId}/grouping`);
  } catch (caught) {
    grouping.value = null;
    groupingError.value = isApiError(caught) ? caught.message : '分组加载失败，请稍后重试';
  } finally {
    groupingLoading.value = false;
  }
}

function openGroupingTab(): void {
  activeTab.value = 'grouping';
  if (!grouping.value && !groupingLoading.value) {
    void loadGrouping();
  }
}

/** 策略 2 才返回侧别固定组与补位来源（GRP-01）；仅已保存分组展示。 */
const groupingFixedSides = computed(() => groupingSideRefs(visibleGrouping.value?.fixedGroups));
const groupingFills = computed(() => groupingFillRows(visibleGrouping.value?.fills));

const canViewLineup = computed(
  () => session.isAuthenticated && hasPermission(session.permissions, LINEUP_VIEW_ANY),
);
const lineupOpponent = computed(() => isOpponentLineupSide(match.value, lineupSide.value));
const lineupStarterMap = computed(() => {
  const map = new Map<string, NonNullable<LineupView['starters'][number]['player']>>();
  lineup.value?.starters.forEach((starter) => {
    if (starter.player) {
      map.set(starter.slotKey, starter.player);
    }
  });
  return map;
});

function lineupStarter(slotKey: string) {
  return lineupStarterMap.value.get(slotKey) ?? null;
}

/** 外挂不进入公开球员页（PLR-10 仅返回正式且 ACTIVE），名单/阵容/分组均按已加载名单的 guest 段排除。 */
const guestPlayerIds = computed(() => guestPlayerIdSet(overviewRoster.value));

/** 比赛详情内的球员统一跳 C18 并携带本场赛季；外挂或外挂集合未解析时返回空对象保持纯展示。 */
function playerLinkProps(
  player: { id: number; name: string },
  markers: LineupPlayerMarkers | null = null,
): MatchPlayerLinkProps {
  if (!guestIdsResolved.value) {
    return {};
  }
  const props = matchPlayerLinkProps(player, {
    season: match.value?.season ?? '',
    guestIds: guestPlayerIds.value,
  });
  if (!markers || !props['aria-label']) {
    return props;
  }
  return { ...props, 'aria-label': `${props['aria-label']}，${markers.label}` };
}

/** 当前查看侧别的阵容球员进球/助攻标识；事件加载中或失败时按无标识展示（P-266）。 */
const lineupEventMarkersMap = computed(() =>
  eventsLoading.value || eventsError.value
    ? new Map<number, LineupPlayerMarkers>()
    : lineupEventMarkers(events.value, lineupSide.value),
);

/** 阵型槽位视图：已落位正式球员带 C18 链接属性，空槽位与外挂保持纯展示。 */
const lineupSlots = computed(() =>
  (lineup.value?.formation.slots ?? []).map((slot) => {
    const player = lineupStarter(slot.slotKey);
    const markers = player ? (lineupEventMarkersMap.value.get(player.id) ?? null) : null;
    return {
      ...slot,
      player,
      markers,
      linkProps: player ? playerLinkProps(player, markers) : {},
    };
  }),
);

const lineupBenchRows = computed(() =>
  (lineup.value?.bench ?? []).map((player) => {
    const markers = lineupEventMarkersMap.value.get(player.id) ?? null;
    return {
      player,
      label: lineupPlayerLabel(player),
      markers,
      linkProps: playerLinkProps(player, markers),
    };
  }),
);

function lineupPlayerLabel(player: { name: string; jersey?: number | null }): string {
  return player.jersey === null || player.jersey === undefined
    ? player.name
    : `${player.name} #${player.jersey}`;
}

function defaultLineupSide(): LineupSide {
  return isInternalMatchType(match.value?.type) ? 0 : ((match.value?.ourSide ?? 0) as LineupSide);
}

async function loadLineup(side: LineupSide): Promise<void> {
  const state = lineupStates[side];
  if (state.loading) {
    return;
  }
  const pageSeq = requestSeq;
  state.sideSeq += 1;
  const sideSeq = state.sideSeq;
  state.loading = true;
  state.error = '';
  let staleReload = false;
  try {
    const result = await api.get<LineupView>(`/matches/${matchId}/lineups/${side}`);
    if (state.sideSeq !== sideSeq) {
      return;
    }
    if (pageSeq !== requestSeq) {
      staleReload = true;
      return;
    }
    state.view = result;
  } catch (caught) {
    if (state.sideSeq !== sideSeq) {
      return;
    }
    if (pageSeq !== requestSeq) {
      staleReload = true;
      return;
    }
    state.view = null;
    state.error = isApiError(caught) ? caught.message : '阵容加载失败，请稍后重试';
  } finally {
    if (state.sideSeq === sideSeq) {
      state.loading = false;
      if (staleReload && activeTab.value === 'lineup' && side === lineupSide.value && !state.view) {
        void loadLineup(side);
      }
    }
  }
}

function switchLineupSide(next: LineupSide): void {
  if (next === lineupSide.value) {
    return;
  }
  lineupSide.value = next;
  const state = lineupStates[next];
  if (!state.view && !state.loading) {
    void loadLineup(next);
  }
}

function openLineupTab(): void {
  activeTab.value = 'lineup';
  if (!lineup.value && !lineupLoading.value) {
    lineupSide.value = defaultLineupSide();
    void loadLineup(lineupSide.value);
  }
}

onMounted(() => {
  void load();
  window.addEventListener('pageshow', onPageShow);
  document.addEventListener('visibilitychange', onVisibilityChange);
  nowTimer = setInterval(() => {
    now.value = Date.now();
  }, 60_000);
});

onBeforeUnmount(() => {
  window.removeEventListener('pageshow', onPageShow);
  document.removeEventListener('visibilitychange', onVisibilityChange);
  if (nowTimer) {
    clearInterval(nowTimer);
    nowTimer = null;
  }
});
</script>

<template>
  <section class="page">
    <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

    <div v-else-if="error" class="state">
      <p class="muted">{{ error }}</p>
      <Button size="small" type="primary" @click="load()">重试</Button>
    </div>

    <template v-else-if="match">
      <header class="card match-hero">
        <div class="match-hero__top">
          <span class="small muted">{{ matchTypeText(match.type) }}</span>
          <Tag class="status-tag" :class="`status-tag--${matchStatusTone(match.status)}`">
            {{ matchStatusText(match.status) }}
          </Tag>
        </div>
        <div class="match-hero__teams">
          <span :class="{ 'team-name--winner': heroWinner === 0 }">{{ match.homeTeamName }}</span>
          <strong>{{ displayedScoreText() }}</strong>
          <span :class="{ 'team-name--winner': heroWinner === 1 }">{{ match.awayTeamName }}</span>
        </div>
        <div v-if="match.resultText" class="match-hero__result">
          <Tag class="status-tag" :class="`status-tag--${resultTone(match.resultText)}`">
            {{ match.resultText }}
          </Tag>
        </div>

        <div v-if="isCancelled" class="voided-banner">
          <p class="notice notice--danger" data-testid="cancelled-banner">
            比赛已取消，报名作废，不占名额、不计考勤
          </p>
          <p class="muted small" data-testid="cancelled-history">
            历史报名：正式 {{ match.confirmedCount }} · 外挂 {{ match.guestCount }} · 候补
            {{ match.waitlistCount }}
          </p>
        </div>
        <p v-else-if="isPostponed" class="notice" data-testid="postponed-banner">
          比赛已延期，等待管理员重新排期；报名记录保留。
        </p>

        <div class="match-hero__actions">
          <Button
            v-if="canViewContent"
            size="small"
            plain
            data-testid="match-photos"
            :loading="photoEntryBusy"
            @click="openPhotos"
          >
            照片
          </Button>
          <Button
            v-if="canInvite"
            size="small"
            type="primary"
            plain
            data-testid="invite-button"
            @click="openInvite"
          >
            邀请队友
          </Button>
          <select
            v-if="canChangeStatus"
            class="status-select"
            data-testid="status-select"
            aria-label="修改比赛状态"
            :disabled="statusBusy"
            @change="onStatusSelect"
          >
            <option
              v-for="option in statusOptionList"
              :key="option.status"
              :value="option.status"
              :selected="option.status === match.status"
              :disabled="option.disabled"
              :title="option.reason"
            >
              {{ option.label }}
            </option>
          </select>
        </div>

        <div class="match-hero__meta muted small" data-testid="match-hero-meta">
          <span>📅 {{ formatDateWithYear(match.startAt) }}</span>
          <span>🕐 {{ formatTimeRange(match.startAt, match.endAt) }}</span>
          <span>⏰ 报名截止 {{ formatDateTime(match.signupDeadline) }}</span>
          <span>🔒 报名锁定 {{ formatDateTime(match.cancelLock) }}</span>
          <span>⚽ {{ ordinalLabel }}</span>
          <span>📍 {{ match.venue }}</span>
        </div>

        <p v-if="statusActionError" class="action-error" data-testid="status-action-error">
          {{ statusActionError }}
        </p>
      </header>

      <nav class="detail-tabs" aria-label="比赛详情分区">
        <button
          type="button"
          class="detail-tab"
          :class="{ 'detail-tab--active': activeTab === 'overview' }"
          @click="activeTab = 'overview'"
        >
          概览
        </button>
        <button
          type="button"
          class="detail-tab"
          :class="{ 'detail-tab--active': activeTab === 'events' }"
          @click="openEventsTab"
        >
          事件
        </button>
        <button
          v-if="canViewLineup"
          type="button"
          class="detail-tab"
          :class="{ 'detail-tab--active': activeTab === 'lineup' }"
          @click="openLineupTab"
        >
          阵容
        </button>
        <button
          v-if="canViewGrouping"
          type="button"
          class="detail-tab"
          :class="{ 'detail-tab--active': activeTab === 'grouping' }"
          @click="openGroupingTab"
        >
          分组
        </button>
      </nav>

      <template v-if="activeTab === 'overview'">
        <div class="overview-grid">
          <section class="card registration-card" data-testid="registration-card">
            <div class="card-head">
              <h2>我的报名</h2>
              <Tag
                v-if="registration || isCancelled"
                class="status-tag"
                :class="`status-tag--${registrationTone}`"
                data-testid="registration-status"
              >
                {{ myRegistrationStatusText || '已作废' }}
              </Tag>
            </div>

            <template v-if="isCancelled">
              <p class="muted">比赛已取消，报名记录仅保留、已作废，不占名额。</p>
              <div class="hero-queue">
                <div class="hero-queue__item">
                  <span>历史报名</span>
                  <b>{{ match.confirmedCount + match.guestCount }}</b>
                </div>
                <div class="hero-queue__item">
                  <span>历史候补</span>
                  <b>{{ match.waitlistCount }}</b>
                </div>
              </div>
            </template>

            <template v-else-if="!session.isAuthenticated">
              <p class="muted">登录后可报名与签到</p>
              <RouterLink :to="loginTarget">
                <Button type="primary" block>去登录</Button>
              </RouterLink>
            </template>

            <template v-else-if="pending">
              <p class="notice" data-testid="pending-banner">
                账号待审核：可以浏览比赛，暂不能报名或签到。
              </p>
              <p v-if="registration" class="muted small">
                当前报名状态：{{ myRegistrationStatusText }}
              </p>
            </template>

            <template v-else>
              <div class="hero-queue queue-progress">
                <div class="hero-queue__item" data-testid="queue-formal">
                  <div class="hero-queue__row">
                    <span>正式</span>
                    <b>{{ match.confirmedCount }} / {{ match.capacity }}</b>
                  </div>
                  <div class="progress">
                    <i
                      :style="{ width: `${queuePercent(match.confirmedCount, match.capacity)}%` }"
                    />
                  </div>
                </div>
                <div class="hero-queue__item" data-testid="queue-guest">
                  <div class="hero-queue__row">
                    <span>外挂</span>
                    <b>{{ match.guestCount }} / {{ match.guestCapacity }}</b>
                  </div>
                  <div class="progress">
                    <i
                      :style="{ width: `${queuePercent(match.guestCount, match.guestCapacity)}%` }"
                    />
                  </div>
                </div>
                <div class="hero-queue__item" data-testid="queue-waitlist">
                  <div class="hero-queue__row">
                    <span>候补</span>
                    <b>{{ match.waitlistCount }} / {{ match.waitlistCapacity }}</b>
                  </div>
                  <div class="progress">
                    <i
                      :style="{
                        width: `${queuePercent(match.waitlistCount, match.waitlistCapacity)}%`,
                      }"
                    />
                  </div>
                </div>
              </div>

              <template v-if="!hasActiveRegistration && signup">
                <template v-if="signup.visible">
                  <Button
                    v-if="signup.action === 'login'"
                    type="primary"
                    block
                    @click="router.push(loginTarget)"
                  >
                    {{ signup.label }}
                  </Button>
                  <Button
                    v-else
                    type="primary"
                    block
                    data-testid="signup-button"
                    :disabled="signup.disabled"
                    :loading="signingUp"
                    @click="signupNow"
                  >
                    {{ signup.label }}
                  </Button>
                  <p v-if="signup.reason" class="hint">{{ signup.reason }}</p>
                </template>
                <p v-else-if="signup.reason" class="hint">{{ signup.reason }}</p>
              </template>

              <template v-else-if="hasActiveRegistration && cancel">
                <div v-if="attendance" class="attendance-status">
                  <p>
                    考勤状态：<strong>{{ ATTENDANCE_STATUS_TEXT[attendance.status] }}</strong>
                  </p>
                  <p class="muted small">
                    来源：{{ attendanceSourceText(attendance.status, attendance.source) || '—' }} ·
                    {{ formatDateTime(attendance.recordedAt) }}
                  </p>
                </div>

                <template v-else-if="!checkInClosed">
                  <Button
                    v-if="confirmed"
                    type="primary"
                    block
                    data-testid="check-in-button"
                    :disabled="!canCheckIn"
                    :loading="checkInLoading"
                    @click="checkIn"
                  >
                    签到
                  </Button>
                  <p v-if="checkInHint" class="hint">{{ checkInHint }}</p>
                </template>

                <Button
                  type="primary"
                  plain
                  block
                  data-testid="cancel-registration"
                  :disabled="cancel.disabled"
                  :loading="cancelling"
                  @click="cancelNow"
                >
                  {{ cancel.label }}
                </Button>
                <p v-if="cancel.reason" class="hint">{{ cancel.reason }}</p>
              </template>
            </template>

            <p v-if="actionMessage" class="hint" data-testid="action-message">
              {{ actionMessage }}
            </p>
            <p v-if="actionError" class="action-error" data-testid="action-error">
              {{ actionError }}
            </p>
            <p v-if="refreshError" class="action-error">
              {{ refreshError }}
              <Button
                size="mini"
                type="primary"
                plain
                data-testid="refresh-retry"
                @click="load(true)"
              >
                重试刷新
              </Button>
            </p>
          </section>

          <div class="overview-side">
            <p v-if="rosterDiffText" class="notice roster-diff" data-testid="roster-diff">
              {{ rosterDiffText }}
            </p>

            <template v-if="!isCancelled">
              <RosterList
                v-if="canViewFullRoster"
                :sections="overviewRoster"
                :loading="overviewRosterLoading"
                :error="overviewRosterError"
                :attendance-error="overviewAttendanceError"
                :admin-url="rosterAdminUrl"
                :season="match.season"
                @retry="loadOverviewRoster(requestSeq)"
                @admin-click="openRosterAdmin"
              />
              <section v-else-if="!session.isAuthenticated" class="card roster-hint">
                <p class="muted">登录后查看名单与考勤</p>
              </section>
              <section v-else-if="pending" class="card roster-hint">
                <p class="muted">账号待审核，暂不可查看全队名单。</p>
              </section>
              <template v-else>
                <p class="hint roster-hint">无全队查看权限，仅显示本人报名。</p>
                <RosterList
                  :sections="overviewRoster"
                  :loading="overviewRosterLoading"
                  :error="overviewRosterError"
                  :attendance-error="overviewAttendanceError"
                  :admin-url="null"
                  :season="match.season"
                  @retry="loadOverviewRoster(requestSeq)"
                />
              </template>
            </template>
          </div>
        </div>
      </template>

      <template v-else-if="activeTab === 'events'">
        <section class="card events-summary">
          <div class="card-head">
            <h2>比赛事件</h2>
            <span class="muted small">{{ events.length }} 条</span>
          </div>
          <div class="stat-grid">
            <div>
              <b>{{ goalCount }}</b
              ><span>进球</span>
            </div>
            <div>
              <b>{{ cardCount }}</b
              ><span>牌</span>
            </div>
            <div>
              <b>{{ substitutionCount }}</b
              ><span>换人</span>
            </div>
          </div>
        </section>

        <section class="card events-panel">
          <div v-if="!checkInClosed && hasEventCreate" class="event-actions">
            <Button
              size="small"
              type="primary"
              :disabled="!canCreateEvent"
              :title="eventDisabledReason"
              @click="openCreate"
            >
              录入事件
            </Button>
            <a
              v-if="showAdminLink"
              class="ghost-link"
              :href="adminEventsUrl"
              @click.prevent="openAdminTarget('/events')"
            >
              去管理后台
            </a>
          </div>

          <div v-if="eventsLoading" class="state state--inline">
            <Loading size="20">事件加载中…</Loading>
          </div>

          <div v-else-if="eventsError" class="state state--inline">
            <p class="muted">{{ eventsError }}</p>
            <Button size="small" @click="loadEvents">重试</Button>
          </div>

          <Empty v-else-if="!events.length" description="还没有事件记录" />

          <div v-else class="team-timeline">
            <div class="timeline-head">
              <span>{{ match.homeTeamName }}</span>
              <span class="muted small">时间</span>
              <span>{{ match.awayTeamName }}</span>
            </div>
            <div
              v-for="event in events"
              :key="event.id"
              class="timeline-row"
              :class="`timeline-row--${event.team === 0 ? 'home' : 'away'}`"
            >
              <div class="timeline-side timeline-side--home">
                <EventCard
                  v-if="event.team === 0"
                  side="home"
                  :type-text="eventTypeText(event.type)"
                  :detail-text="eventDetail(event)"
                  :team-text="teamName(event.team)"
                  :can-edit="canEditEvent(event)"
                  :can-delete="canDeleteEvent()"
                  :deleting="deletingEventId === event.id"
                  @edit="openEdit(event)"
                  @delete="deleteEventNow(event)"
                />
              </div>
              <div class="timeline-axis">
                <span class="timeline-time">{{ eventTime(event) }}</span>
                <span class="timeline-dot" />
              </div>
              <div class="timeline-side timeline-side--away">
                <EventCard
                  v-if="event.team === 1"
                  side="away"
                  :type-text="eventTypeText(event.type)"
                  :detail-text="eventDetail(event)"
                  :team-text="teamName(event.team)"
                  :can-edit="canEditEvent(event)"
                  :can-delete="canDeleteEvent()"
                  :deleting="deletingEventId === event.id"
                  @edit="openEdit(event)"
                  @delete="deleteEventNow(event)"
                />
              </div>
            </div>
          </div>
        </section>
      </template>

      <template v-else-if="activeTab === 'lineup'">
        <section class="card lineup-summary">
          <div class="card-head">
            <h2>阵容</h2>
            <span class="muted small">{{ lineup?.formation.name ?? '尚未安排' }}</span>
          </div>
          <div class="lineup-side-switch">
            <button
              type="button"
              class="lineup-side"
              :class="{ 'lineup-side--active': lineupSide === 0 }"
              @click="switchLineupSide(0)"
            >
              {{ match.homeTeamName }}
            </button>
            <button
              type="button"
              class="lineup-side"
              :class="{ 'lineup-side--active': lineupSide === 1 }"
              @click="switchLineupSide(1)"
            >
              {{ match.awayTeamName }}
            </button>
          </div>
          <p v-if="lineupOpponent" class="muted small">对手方仅展示阵型与占位，不展示球员。</p>
        </section>

        <section class="card lineup-panel">
          <div v-if="lineupLoading" class="lineup-pitch lineup-pitch--loading">
            <Loading size="20">阵容加载中…</Loading>
          </div>

          <div v-else-if="lineupError" class="state state--inline">
            <p class="muted">{{ lineupError }}</p>
            <Button size="small" @click="loadLineup(lineupSide)">重试</Button>
          </div>

          <template v-else-if="lineup">
            <div class="lineup-pitch">
              <span class="lineup-pitch-line" />
              <span class="lineup-pitch-circle" />
              <template v-for="slot in lineupSlots" :key="slot.slotKey">
                <component
                  :is="slot.linkProps.to ? RouterLink : 'span'"
                  class="lineup-slot"
                  :class="{
                    'lineup-slot--filled': slot.player,
                    'lineup-slot--link': Boolean(slot.linkProps.to),
                  }"
                  :style="{ left: `${slot.x}%`, top: `${slot.y}%` }"
                  v-bind="slot.linkProps"
                >
                  <template v-if="slot.player">
                    <b>{{ slot.player.jersey ?? '—' }}</b>
                    <small>{{ slot.player.name }}</small>
                    <LineupMarkers
                      v-if="slot.markers"
                      class="lineup-slot__markers"
                      :markers="slot.markers"
                    />
                  </template>
                  <span v-else class="lineup-slot__empty">{{ positionText(slot.role) }}</span>
                </component>
              </template>
            </div>

            <div class="lineup-bench">
              <div class="card-head">
                <h3>替补</h3>
                <span class="muted small">{{ lineup.bench.length }} 人</span>
              </div>
              <p v-if="lineupOpponent" class="muted small">对手方不录入球员。</p>
              <div v-else-if="lineup.bench.length" class="lineup-bench-list">
                <component
                  :is="row.linkProps.to ? RouterLink : 'span'"
                  v-for="row in lineupBenchRows"
                  :key="row.player.id"
                  class="lineup-bench-item"
                  :class="{ 'lineup-bench-item--link': Boolean(row.linkProps.to) }"
                  v-bind="row.linkProps"
                >
                  {{ row.label }}
                  <LineupMarkers
                    v-if="row.markers"
                    class="lineup-bench-markers"
                    :markers="row.markers"
                  />
                </component>
              </div>
              <p v-else class="muted small">暂无替补</p>
            </div>
          </template>
        </section>
      </template>

      <template v-else-if="activeTab === 'grouping'">
        <section class="card grouping-summary">
          <div class="card-head">
            <h2>队内分组</h2>
            <RouterLink class="ghost-link" to="/grouping-rules">查看分组规则</RouterLink>
          </div>
          <p class="grouping-summary__status muted small">
            {{ visibleGrouping ? '已保存' : '尚未生成' }}
            <template
              v-if="
                visibleGrouping &&
                visibleGrouping.strategy !== null &&
                visibleGrouping.strategy !== undefined
              "
            >
              · 策略：{{
                groupingStrategyText(visibleGrouping.strategy, visibleGrouping.strategyLabel)
              }}
            </template>
          </p>
          <div class="stat-grid">
            <div>
              <b>{{ groupingTotal('A') }}</b
              ><span>{{ groupingTeamLabel('A') }}</span>
            </div>
            <div>
              <b>{{ groupingTotal('B') }}</b
              ><span>{{ groupingTeamLabel('B') }}</span>
            </div>
            <div>
              <b>{{ (visibleGrouping?.diff ?? 0).toFixed(2) }}</b
              ><span>分差</span>
            </div>
          </div>
          <p v-for="side in groupingFixedSides" :key="side" class="grouping-fixed-side small">
            {{ side }}
          </p>
        </section>

        <section class="card grouping-panel">
          <div v-if="groupingLoading" class="state state--inline">
            <Loading size="20">分组加载中…</Loading>
          </div>

          <div v-else-if="groupingError" class="state state--inline">
            <p class="muted">{{ groupingError }}</p>
            <Button size="small" @click="loadGrouping">重试</Button>
          </div>

          <Empty v-else-if="!visibleGrouping" description="尚未生成分组" />

          <template v-else>
            <div class="grouping-warnings">
              <p
                v-for="warning in visibleGrouping?.warnings ?? []"
                :key="warning"
                class="grouping-warning"
              >
                {{ warning }}
              </p>
            </div>

            <div v-if="groupingFills.length" class="grouping-fills">
              <p class="small muted">自动补位（机动池）</p>
              <p v-for="fill in groupingFills" :key="fill" class="small">{{ fill }}</p>
            </div>

            <div class="grouping-board">
              <section v-for="team in groupingTeams" :key="team" class="grouping-column">
                <header class="grouping-head">
                  <h3>{{ team }} 队 · {{ groupingTeamLabel(team) }}</h3>
                  <span class="muted small">{{ groupingTotal(team) }} 分</span>
                </header>
                <div
                  v-for="bucket in groupingPositionBuckets"
                  :key="bucket.key"
                  class="grouping-position"
                >
                  <p class="grouping-position__title">{{ bucket.label }}</p>
                  <component
                    :is="row.linkProps.to ? RouterLink : 'div'"
                    v-for="row in groupingRows(team, bucket.key)"
                    :key="row.player.playerId"
                    class="grouping-row"
                    :class="{ 'grouping-row--link': Boolean(row.linkProps.to) }"
                    v-bind="row.linkProps"
                  >
                    <span class="grouping-row__label">
                      {{ row.label }}
                      <span v-if="row.player.captain" class="grouping-captain">队长</span>
                    </span>
                    <span class="grouping-row__meta">
                      <SkillStars
                        v-if="row.player.finalScore != null"
                        :skill="row.player.finalScore"
                      />
                      <small>{{ (row.player.finalScore ?? 0).toFixed(2) }}</small>
                    </span>
                  </component>
                  <p v-if="!groupingRows(team, bucket.key).length" class="muted small">—</p>
                </div>
              </section>
            </div>

            <div class="grouping-distribution">
              <div v-for="row in groupingPositionRows" :key="row.position">
                <span>{{ row.label }}</span>
                <b>{{ row.a }} : {{ row.b }}</b>
              </div>
            </div>
          </template>
        </section>
      </template>
    </template>

    <Popup v-model:show="eventModalOpen" position="bottom" round :style="{ maxHeight: '90%' }">
      <div class="event-modal">
        <div class="card-head">
          <h2>{{ editingEvent ? '编辑事件' : '录入事件' }}</h2>
        </div>

        <label class="event-field">
          <span>类型</span>
          <select v-model.number="form.type">
            <option v-for="type in allowedTypes" :key="type" :value="type">
              {{ EVENT_TYPE_TEXT[type] }}
            </option>
          </select>
        </label>

        <label class="event-field">
          <span>球队</span>
          <select v-model.number="form.team" :disabled="teamLocked">
            <option :value="0">{{ teamName(0) }}</option>
            <option :value="1">{{ teamName(1) }}</option>
          </select>
        </label>

        <template v-if="form.type === 2">
          <label class="event-field">
            <span>换上</span>
            <select v-model.number="form.inPlayerId">
              <option :value="null">请选择</option>
              <option v-for="player in eventTeamPlayers" :key="player.id" :value="player.id">
                {{ player.name }}{{ player.jersey == null ? '' : ' #' + player.jersey }}
              </option>
            </select>
          </label>
          <label class="event-field">
            <span>换下</span>
            <select v-model.number="form.outPlayerId">
              <option :value="null">请选择</option>
              <option v-for="player in eventTeamPlayers" :key="player.id" :value="player.id">
                {{ player.name }}{{ player.jersey == null ? '' : ' #' + player.jersey }}
              </option>
            </select>
          </label>
        </template>

        <template v-else>
          <label class="event-field">
            <span>球员</span>
            <select v-model.number="form.playerId">
              <option :value="null">请选择</option>
              <option v-for="player in playerOptions" :key="player.id" :value="player.id">
                {{ player.name }}{{ player.jersey == null ? '' : ' #' + player.jersey }}
              </option>
            </select>
          </label>
          <label v-if="form.type === 0" class="event-field">
            <span>助攻（可选）</span>
            <select v-model.number="form.assistPlayerId">
              <option :value="null">无</option>
              <option v-for="player in eventTeamPlayers" :key="player.id" :value="player.id">
                {{ player.name }}{{ player.jersey == null ? '' : ' #' + player.jersey }}
              </option>
            </select>
          </label>
          <label v-if="form.type === 0" class="event-field event-field--inline">
            <span>点球</span>
            <input v-model="form.penalty" type="checkbox" />
          </label>
        </template>

        <label class="event-field">
          <span>半场</span>
          <select v-model.number="form.half">
            <option :value="0">上半场</option>
            <option :value="1">下半场</option>
          </select>
        </label>

        <label class="event-field">
          <span>时间（分钟）</span>
          <input v-model.number="form.minute" type="number" min="1" max="120" placeholder="1–120" />
        </label>

        <p v-if="selectorError" class="action-error">
          {{ selectorError }}
          <a
            v-if="showAdminLink"
            :href="adminGroupingUrl"
            @click.prevent="openAdminTarget('/grouping')"
          >
            去 B06 重新生成分组
          </a>
          <span v-else>请联系管理员到 B06 重新生成分组</span>
        </p>
        <p v-if="eventFormError" class="action-error">{{ eventFormError }}</p>

        <Button
          type="primary"
          block
          :loading="eventSubmitting"
          :disabled="eventSubmitting"
          @click="submitEvent"
        >
          {{ editingEvent ? '保存修改' : '保存事件' }}
        </Button>
      </div>
    </Popup>

    <InviteDialog
      :show="inviteOpen"
      :submitting="inviteSubmitting"
      :result="inviteResult"
      :error="inviteError"
      @update:show="closeInvite"
      @submit="submitInvite"
      @copy="copyInvite"
    />

    <StatusChangeDialog
      :show="statusDialogOpen"
      :mode="statusDialogMode"
      :initial-start-at="statusInitialStart"
      :initial-end-at="statusInitialEnd"
      :submitting="statusSubmitting"
      :error="statusError"
      @update:show="statusDialogOpen = $event"
      @submit="submitStatusDialog"
    />
  </section>
</template>

<style scoped>
.status-select {
  flex: 0 0 auto;
  height: var(--van-button-small-height);
  padding: 0 10px;
  color: #ffffff;
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  text-align: center;
  text-align-last: center;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid rgba(255, 255, 255, 0.22);
  border-radius: var(--van-button-radius);
}

.status-select option {
  color: var(--yh-ink);
  background: var(--yh-surface);
}

.voided-banner {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.roster-diff {
  margin: 12px 0 0;
}

.roster-hint {
  margin-top: 12px;
}
</style>
