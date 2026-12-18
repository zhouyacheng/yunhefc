<script setup lang="ts">
import type { QueryParams } from '@yunhefc/api-client';
import { describeError, newIdempotencyKey, resolveWriteConflict } from '@yunhefc/api-client';
import {
  ATTENDANCE_VIEW_ANY,
  MATCH_CREATE_ANY,
  MATCH_EDIT_ANY,
  MATCH_STATUS_ANY,
  REGISTRATION_REMOVE_ANY,
  SETTINGS_VIEW_ANY,
  hasPermission,
} from '@yunhefc/permissions';
import type {
  CapacityDefaults,
  MatchAdmin,
  MatchCreate,
  MatchSide,
  MatchStatusCommandOption,
  MatchType,
  MatchUpdate,
  Page,
  PlayerAdmin,
  Registration,
  RegistrationRow,
  SystemSettings,
} from '@yunhefc/shared';
import {
  DEFAULT_CANCEL_LOCK_TIME,
  DEFAULT_CAPACITY_DEFAULTS,
  DEFAULT_SIGNUP_DEADLINE_TIME,
  MATCH_STATUS_CANCELLED,
  MATCH_STATUS_POSTPONED,
  MATCH_STATUS_TEXT,
  MATCH_TYPE_TEXT,
  REGISTRATION_STATUS,
  REGISTRATION_STATUS_TEXT,
  capacityDefaults,
  deriveMatchDeadlines,
  formatDateTime,
  matchCancellable,
  matchCapacityError,
  matchCreationMethodText,
  matchDeadlineError,
  matchManualToggleable,
  matchPostponable,
  matchRegistrationAddable,
  matchReschedulable,
  matchScheduleError,
  matchScorePairError,
  matchSeasonEditError,
  matchSeasonError,
  matchStatusCommandOptions,
  matchStatusText,
  matchStatusTone,
  matchTypeText,
  playerLabel,
  playerTypeText,
  positionText,
} from '@yunhefc/shared';
import { usePagedFeed } from '@yunhefc/shared/use-paged-feed';
import type { TableInstance } from 'element-plus';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onMounted, reactive, ref } from 'vue';

import { api } from '../api/client';
import { orderRosterRows, rosterSummary } from '../features/match-roster/roster';
import { collectAllPages } from '../features/paging/collect-pages';
import { pickSignupCandidates } from '../features/players/candidates';
import {
  SHANGHAI_OFFSET_MS,
  fromPickerDate,
  shanghaiDayAt,
  toPickerDate,
} from '../features/time/picker';
import { useSessionStore } from '../stores/session';

type MatchDialogMode = 'create' | 'edit';
type ScheduleDialogMode = 'postpone' | 'reschedule';

interface ItemsResponse<T> {
  items: T[];
}

type RegistrationResponse = {
  registration: Pick<Registration, 'id' | 'status'>;
};

interface MatchFormState {
  title: string;
  type: MatchType;
  startAt: Date | null;
  endAt: Date | null;
  signupDeadline: Date | null;
  cancelLock: Date | null;
  venue: string;
  competition: string;
  season: string;
  homeTeamName: string;
  awayTeamName: string;
  ourSide: MatchSide;
  capacity: number;
  guestCapacity: number;
  waitlistCapacity: number;
  includeGuests: boolean;
  scoreHome: number | null;
  scoreAway: number | null;
}

interface ScheduleFormState {
  startAt: Date | null;
  endAt: Date | null;
}

const TWO_HOURS_MS = 2 * 60 * 60 * 1000;

const session = useSessionStore();
const canCreate = computed(() => hasPermission(session.permissions, MATCH_CREATE_ANY));
const canEdit = computed(() => hasPermission(session.permissions, MATCH_EDIT_ANY));
const canStatus = computed(() => hasPermission(session.permissions, MATCH_STATUS_ANY));
const canViewSettings = computed(() => hasPermission(session.permissions, SETTINGS_VIEW_ANY));
const canViewRoster = computed(() => hasPermission(session.permissions, ATTENDANCE_VIEW_ANY));
// 复用移除权限作为管理员报名写操作门禁（05 §5.1 登记为 REG-07/08 共用）。
const canAddRegistration = computed(() =>
  hasPermission(session.permissions, REGISTRATION_REMOVE_ANY),
);

const statusOptions = [
  { value: '', text: '全部状态' },
  ...Object.entries(MATCH_STATUS_TEXT).map(([value, text]) => ({
    value: String(value),
    text,
  })),
];
const typeOptions = [
  { value: '', text: '全部类型' },
  ...Object.entries(MATCH_TYPE_TEXT).map(([value, text]) => ({
    value: String(value),
    text,
  })),
];
const matchTypeOptions = Object.entries(MATCH_TYPE_TEXT).map(([value, text]) => ({
  value: Number(value) as MatchType,
  text,
}));

const status = ref<string>('');
const type = ref<string>('');
const season = ref('');
const seasons = ref<string[]>([]);
const dateRange = ref<[string, string] | null>(null);
const sort = ref('startAt:desc');
const tableRef = ref<TableInstance>();

/** 筛选 token：key 变更触发清空重取；fetchPage 读 live 筛选。 */
function filtersKey(): string {
  return `${status.value}|${type.value}|${season.value}|${dateRange.value ? dateRange.value.join('~') : ''}|${sort.value}`;
}

const listFeed = usePagedFeed<MatchAdmin>({
  fetchPage: ({ page, pageSize }) => {
    const query: QueryParams = {
      scope: 'all',
      sort: sort.value,
      page,
      pageSize,
    };
    if (status.value !== '') {
      query.status = Number(status.value);
    }
    if (type.value !== '') {
      query.type = Number(type.value);
    }
    if (season.value !== '') {
      query.season = season.value;
    }
    if (dateRange.value) {
      query.startDate = dateRange.value[0];
      query.endDate = dateRange.value[1];
    }
    return api.get<Page<MatchAdmin>>('/matches', { query });
  },
  initialKey: filtersKey(),
  errorText: '加载失败，请稍后重试',
});
const { items: rows, total, page, pageSize, loading, error } = listFeed;

const hasActiveFilters = computed(
  () =>
    status.value !== '' ||
    type.value !== '' ||
    season.value !== '' ||
    dateRange.value !== null ||
    sort.value !== 'startAt:desc',
);

const matchDialog = reactive({
  visible: false,
  mode: 'create' as MatchDialogMode,
  submitting: false,
  error: '',
  match: null as MatchAdmin | null,
});
const matchForm = reactive<MatchFormState>(defaultMatchForm());
const deadlineTouched = reactive({ signupDeadline: false, cancelLock: false });
const deadlineTimeDefaults = reactive({
  signupDeadlineTime: DEFAULT_SIGNUP_DEADLINE_TIME,
  cancelLockTime: DEFAULT_CANCEL_LOCK_TIME,
});
const deadlineSettingsLoaded = ref(false);

const scheduleDialog = reactive({
  visible: false,
  mode: 'postpone' as ScheduleDialogMode,
  submitting: false,
  error: '',
  match: null as MatchAdmin | null,
});
const scheduleForm = reactive<ScheduleFormState>({ startAt: null, endAt: null });

const cancelDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  match: null as MatchAdmin | null,
});
const cancelForm = reactive({ reason: '' });

const rosterDrawer = reactive({
  visible: false,
  match: null as MatchAdmin | null,
  loading: false,
  error: '',
});
const rosterRows = ref<RegistrationRow[]>([]);
const rosterPage = ref(1);
const rosterPageSize = ref(10);
const rosterCounts = computed(() => rosterSummary(rosterRows.value));
const pagedRosterRows = computed(() => {
  const start = (rosterPage.value - 1) * rosterPageSize.value;
  return rosterRows.value.slice(start, start + rosterPageSize.value);
});
let rosterSeq = 0;

const addRegistrationDialog = reactive({
  visible: false,
  playerId: null as number | null,
  players: [] as PlayerAdmin[],
  loading: false,
  submitting: false,
  error: '',
});

const actionBusy = ref<string | null>(null);
let matchSubmitKey: string | null = null;

const totalCapacity = computed(() => {
  const capacity = Number.isFinite(matchForm.capacity) ? matchForm.capacity : 0;
  const guestCapacity = Number.isFinite(matchForm.guestCapacity) ? matchForm.guestCapacity : 0;
  return capacity + guestCapacity;
});
const ourSideNeeded = computed(() => matchForm.type === 0 || matchForm.type === 3);
const matchDialogTitle = computed(() => (matchDialog.mode === 'create' ? '创建比赛' : '编辑比赛'));

function statusTag(statusCode: number): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  const tone = matchStatusTone(statusCode);
  return tone === 'neutral' ? 'info' : tone;
}

function currentShanghaiSeason(): string {
  return String(new Date(Date.now() + SHANGHAI_OFFSET_MS).getUTCFullYear());
}

function defaultMatchForm(): MatchFormState {
  const startAt = toPickerDate(shanghaiDayAt(1, 20).toISOString())!;
  return {
    title: '橙队VS兰队',
    type: 1,
    startAt,
    endAt: new Date(startAt.getTime() + TWO_HOURS_MS),
    signupDeadline: null,
    cancelLock: null,
    venue: '聚龙足球场',
    competition: '',
    season: currentShanghaiSeason(),
    homeTeamName: '橙队',
    awayTeamName: '兰队',
    ourSide: 0,
    capacity: DEFAULT_CAPACITY_DEFAULTS.capacity,
    guestCapacity: DEFAULT_CAPACITY_DEFAULTS.guestCapacity,
    waitlistCapacity: DEFAULT_CAPACITY_DEFAULTS.waitlistCapacity,
    includeGuests: true,
    scoreHome: 0,
    scoreAway: 0,
  };
}

function resetMatchForm(source?: MatchFormState): void {
  Object.assign(matchForm, source ?? defaultMatchForm());
}

async function loadSeasons(): Promise<void> {
  try {
    const result = await api.get<ItemsResponse<string>>('/matches/seasons');
    seasons.value = result.items;
  } catch {
    // 赛季选项失败不阻塞列表；下拉仅保留「全部赛季」。
  }
}

async function fetchAuthoritative(id: number): Promise<MatchAdmin> {
  return api.get<MatchAdmin>(`/matches/${id}`);
}

function closeAllDialogs(): void {
  matchDialog.visible = false;
  scheduleDialog.visible = false;
  cancelDialog.visible = false;
}

/** 写操作统一错误口径：冲突分类与刷新交 resolveWriteConflict（match 域，报名域码防御性并入）。 */
async function reportWriteError(
  caught: unknown,
  inlineError?: (message: string) => void,
): Promise<void> {
  const conflict = await resolveWriteConflict(caught, 'match', () => listFeed.reload());
  if (conflict) {
    closeAllDialogs();
    ElMessage.error(
      conflict.kind === 'version'
        ? '已被他人修改，请刷新后重试'
        : describeError(caught, '比赛状态已变更，请刷新后重试'),
    );
    return;
  }
  const message = describeError(caught, '操作失败，请稍后重试');
  if (inlineError) {
    inlineError(message);
  } else {
    ElMessage.error(message);
  }
}

function onFilterChange(): void {
  void listFeed.refreshKey(filtersKey());
}

function onSortChange({ prop, order }: { prop: string; order: string | null }): void {
  const fields = ['season', 'seasonMatchNo', 'startAt', 'endAt', 'type'];
  sort.value =
    order && fields.includes(prop)
      ? `${prop}:${order === 'ascending' ? 'asc' : 'desc'}`
      : 'startAt:desc';
  void listFeed.refreshKey(filtersKey());
}

function resetFilters(): void {
  status.value = '';
  type.value = '';
  season.value = '';
  dateRange.value = null;
  sort.value = 'startAt:desc';
  tableRef.value?.clearSort();
  void listFeed.refreshKey(filtersKey());
}

function onPageChange(next: number): void {
  void listFeed.setPage(next);
}

function onSizeChange(next: number): void {
  void listFeed.setPageSize(next);
}

// ---------------------------------------------------------------- dialogs

async function loadMatchSettings(): Promise<SystemSettings | null> {
  if (!canViewSettings.value) {
    return null;
  }
  try {
    const result = await api.get<{ settings: SystemSettings }>('/settings');
    return result.settings;
  } catch {
    return null;
  }
}

async function loadCapacityDefaults(): Promise<CapacityDefaults> {
  const settings = await loadMatchSettings();
  return settings ? capacityDefaults(settings) : capacityDefaults();
}

async function loadDeadlineTimeDefaults(): Promise<boolean> {
  const settings = await loadMatchSettings();
  if (!settings) {
    return false;
  }
  deadlineTimeDefaults.signupDeadlineTime =
    settings.signupDeadlineTime ?? DEFAULT_SIGNUP_DEADLINE_TIME;
  deadlineTimeDefaults.cancelLockTime =
    settings.cancelLockTime ?? DEFAULT_CANCEL_LOCK_TIME;
  return true;
}

/** 按系统设置推导开赛前一天的报名截止/锁定（picker 墙钟 Date）。 */
function derivedDeadlines(startAt: Date | null): {
  signupDeadline: Date | null;
  cancelLock: Date | null;
} {
  const apiStart = fromPickerDate(startAt);
  if (!apiStart) {
    return { signupDeadline: null, cancelLock: null };
  }
  const derived = deriveMatchDeadlines(
    apiStart.toISOString(),
    deadlineTimeDefaults.signupDeadlineTime,
    deadlineTimeDefaults.cancelLockTime,
  );
  if (!derived) {
    return { signupDeadline: null, cancelLock: null };
  }
  return {
    signupDeadline: toPickerDate(derived.signupDeadline),
    cancelLock: toPickerDate(derived.cancelLock),
  };
}

function onMatchScheduleChange(): void {
  if (matchDialog.mode !== 'edit' || !deadlineSettingsLoaded.value) {
    return;
  }
  const derived = derivedDeadlines(matchForm.startAt);
  if (!deadlineTouched.signupDeadline) {
    matchForm.signupDeadline = derived.signupDeadline;
  }
  if (!deadlineTouched.cancelLock) {
    matchForm.cancelLock = derived.cancelLock;
  }
}

function scheduleChangedFromOriginal(): boolean {
  const original = matchDialog.match;
  if (!original) {
    return true;
  }
  const start = fromPickerDate(matchForm.startAt);
  const end = fromPickerDate(matchForm.endAt);
  return (
    start?.getTime() !== Date.parse(original.startAt) ||
    end?.getTime() !== Date.parse(original.endAt)
  );
}

/**
 * 截止/锁定前端校验时机：已读取系统设置则校验实际值；起止未变校验现有值；
 * 无设置查看权限且起止变化时，未手改字段由后端按系统设置重算，仅在两个字段都手改后校验。
 */
function shouldValidateEditDeadlines(): boolean {
  if (deadlineSettingsLoaded.value) {
    return true;
  }
  if (!scheduleChangedFromOriginal()) {
    return true;
  }
  return deadlineTouched.signupDeadline && deadlineTouched.cancelLock;
}

async function openCreate(): Promise<void> {
  if (!canCreate.value) {
    return;
  }
  const defaults = await loadCapacityDefaults();
  resetMatchForm({ ...defaultMatchForm(), ...defaults });
  matchDialog.mode = 'create';
  matchDialog.match = null;
  matchDialog.error = '';
  deadlineTouched.signupDeadline = false;
  deadlineTouched.cancelLock = false;
  matchSubmitKey = newIdempotencyKey();
  matchDialog.visible = true;
}

async function openEdit(row: MatchAdmin): Promise<void> {
  if (!canEdit.value || actionBusy.value !== null) {
    return;
  }
  actionBusy.value = `edit:${row.id}`;
  try {
    const [detail, timesLoaded] = await Promise.all([
      fetchAuthoritative(row.id),
      loadDeadlineTimeDefaults(),
    ]);
    deadlineSettingsLoaded.value = timesLoaded;
    resetMatchForm({
      title: detail.title,
      type: detail.type,
      startAt: toPickerDate(detail.startAt),
      endAt: toPickerDate(detail.endAt),
      signupDeadline: toPickerDate(detail.signupDeadline),
      cancelLock: toPickerDate(detail.cancelLock),
      venue: detail.venue,
      competition: detail.competition ?? '',
      season: detail.season,
      homeTeamName: detail.homeTeamName,
      awayTeamName: detail.awayTeamName,
      ourSide: (detail.ourSide ?? 0) as MatchSide,
      capacity: detail.capacity,
      guestCapacity: detail.guestCapacity,
      waitlistCapacity: detail.waitlistCapacity,
      includeGuests: detail.includeGuests,
      scoreHome: detail.scoreHome ?? null,
      scoreAway: detail.scoreAway ?? null,
    });
    deadlineTouched.signupDeadline = false;
    deadlineTouched.cancelLock = false;
    matchDialog.mode = 'edit';
    matchDialog.match = detail;
    matchDialog.error = '';
    matchDialog.visible = true;
  } catch (caught) {
    ElMessage.error(describeError(caught, '比赛详情加载失败'));
  } finally {
    actionBusy.value = null;
  }
}

async function openSchedule(row: MatchAdmin, mode: ScheduleDialogMode): Promise<void> {
  if (!canEdit.value || actionBusy.value !== null) {
    return;
  }
  actionBusy.value = `${mode}:${row.id}`;
  try {
    const detail = await fetchAuthoritative(row.id);
    if (mode === 'postpone' && !matchPostponable(detail.status)) {
      ElMessage.warning('当前状态不可延期。');
      await listFeed.reload();
      return;
    }
    if (mode === 'reschedule' && !matchReschedulable(detail.status)) {
      ElMessage.warning('仅已延期比赛可重新排期。');
      await listFeed.reload();
      return;
    }
    scheduleDialog.match = detail;
    scheduleDialog.mode = mode;
    scheduleDialog.error = '';
    scheduleForm.startAt = toPickerDate(detail.startAt);
    scheduleForm.endAt = toPickerDate(detail.endAt);
    scheduleDialog.visible = true;
  } catch (caught) {
    ElMessage.error(describeError(caught, '比赛详情加载失败'));
  } finally {
    actionBusy.value = null;
  }
}

function openCancel(row: MatchAdmin): void {
  if (!canStatus.value || !matchCancellable(row.status)) {
    return;
  }
  cancelDialog.match = row;
  cancelForm.reason = '';
  cancelDialog.error = '';
  cancelDialog.visible = true;
}

// ---------------------------------------------------------------- roster

/** 报名名单接口按单一 status 过滤，确认与候补分两次全量读取后合并。 */
function fetchAllRegistrations(matchId: number, status: number): Promise<RegistrationRow[]> {
  return collectAllPages((page, pageSize) =>
    api.get<Page<RegistrationRow>>(`/matches/${matchId}/registrations`, {
      query: { status, page, pageSize },
    }),
  );
}

async function loadRoster(matchId: number): Promise<void> {
  const seq = ++rosterSeq;
  rosterDrawer.loading = true;
  rosterDrawer.error = '';
  try {
    const [confirmed, waitlist] = await Promise.all([
      fetchAllRegistrations(matchId, REGISTRATION_STATUS.CONFIRMED),
      fetchAllRegistrations(matchId, REGISTRATION_STATUS.WAITLISTED),
    ]);
    if (seq !== rosterSeq) {
      return;
    }
    rosterRows.value = orderRosterRows(confirmed, waitlist);
    rosterPage.value = 1;
  } catch (caught) {
    if (seq !== rosterSeq) {
      return;
    }
    rosterRows.value = [];
    rosterDrawer.error = describeError(caught, '名单加载失败，请稍后重试');
  } finally {
    if (seq === rosterSeq) {
      rosterDrawer.loading = false;
    }
  }
}

function openRoster(row: MatchAdmin): void {
  if (!canViewRoster.value) {
    return;
  }
  // 换比赛先清空，避免加载期间头部短暂显示上一场的人数。
  rosterRows.value = [];
  rosterPage.value = 1;
  rosterDrawer.match = row;
  rosterDrawer.visible = true;
  void loadRoster(row.id);
}

function onRosterPageChange(next: number): void {
  rosterPage.value = next;
}

function onRosterSizeChange(next: number): void {
  rosterPageSize.value = next;
  rosterPage.value = 1;
}

function registrationStatusTag(status: number): 'success' | 'warning' {
  return status === REGISTRATION_STATUS.CONFIRMED ? 'success' : 'warning';
}

async function loadAddRegistrationCandidates(): Promise<void> {
  const players = await collectAllPages((page, pageSize) =>
    api.get<Page<PlayerAdmin>>('/players', {
      query: { type: 1, status: 1, page, pageSize },
    }),
  );
  const registered = new Set(rosterRows.value.map((row) => row.player.id));
  addRegistrationDialog.players = pickSignupCandidates(players, registered);
  if (
    addRegistrationDialog.playerId !== null &&
    !addRegistrationDialog.players.some((player) => player.id === addRegistrationDialog.playerId)
  ) {
    addRegistrationDialog.playerId = null;
  }
}

async function openAddRegistration(): Promise<void> {
  const match = rosterDrawer.match;
  if (!match || !canAddRegistration.value || !matchRegistrationAddable(match.status)) {
    return;
  }
  addRegistrationDialog.visible = true;
  addRegistrationDialog.playerId = null;
  addRegistrationDialog.players = [];
  addRegistrationDialog.error = '';
  addRegistrationDialog.loading = true;
  try {
    await loadAddRegistrationCandidates();
  } catch (caught) {
    addRegistrationDialog.error = describeError(caught, '球员列表加载失败');
  } finally {
    addRegistrationDialog.loading = false;
  }
}

async function reportAddRegistrationError(match: MatchAdmin, caught: unknown): Promise<void> {
  const conflict = await resolveWriteConflict(caught, 'match', async () => {
    await listFeed.reload();
    await loadRoster(match.id);
  });
  if (conflict) {
    try {
      await loadAddRegistrationCandidates();
    } catch {
      // 候选刷新失败不覆盖冲突提示。
    }
  }
  addRegistrationDialog.error = describeError(caught, '补录失败，请稍后重试');
}

async function submitAddRegistration(): Promise<void> {
  const match = rosterDrawer.match;
  if (!match || addRegistrationDialog.playerId === null || addRegistrationDialog.submitting) {
    return;
  }
  addRegistrationDialog.submitting = true;
  addRegistrationDialog.error = '';
  try {
    const result = await api.post<RegistrationResponse>(
      `/matches/${match.id}/registrations`,
      { playerId: addRegistrationDialog.playerId },
      { idempotencyKey: newIdempotencyKey() },
    );
    ElMessage.success('已补录报名');
    addRegistrationDialog.visible = false;
    await loadRoster(match.id);
    // 按返回的报名 id 定位新行，避免并发补录时提交前计数导致页码偏移。
    const index = rosterRows.value.findIndex((row) => row.id === result.registration.id);
    rosterPage.value = index >= 0 ? Math.floor(index / rosterPageSize.value) + 1 : 1;
    try {
      await listFeed.reload();
    } catch {
      ElMessage.warning('报名已补录，但比赛列表刷新失败，请手动刷新');
    }
  } catch (caught) {
    await reportAddRegistrationError(match, caught);
  } finally {
    addRegistrationDialog.submitting = false;
  }
}

// ---------------------------------------------------------------- validation

function validateMatchForm(mode: MatchDialogMode): string | null {
  if (!matchForm.title.trim()) {
    return '请输入比赛名称';
  }
  if (!matchForm.venue.trim()) {
    return '请输入比赛场地';
  }
  if (!matchForm.homeTeamName.trim()) {
    return '请输入主队名称';
  }
  if (!matchForm.awayTeamName.trim()) {
    return '请输入客队名称';
  }
  const startAt = fromPickerDate(matchForm.startAt);
  const endAt = fromPickerDate(matchForm.endAt);
  if (!startAt || !endAt) {
    return '请选择开始与结束时间';
  }
  const scheduleError = matchScheduleError(startAt.toISOString(), endAt.toISOString());
  if (scheduleError) {
    return scheduleError;
  }
  if (mode === 'edit') {
    if (
      (deadlineTouched.signupDeadline && !matchForm.signupDeadline) ||
      (deadlineTouched.cancelLock && !matchForm.cancelLock)
    ) {
      return '请选择报名截止时间与报名锁定时间';
    }
    if (shouldValidateEditDeadlines()) {
      const deadlineError = matchDeadlineError(
        startAt.toISOString(),
        fromPickerDate(matchForm.signupDeadline)?.toISOString(),
        fromPickerDate(matchForm.cancelLock)?.toISOString(),
      );
      if (deadlineError) {
        return deadlineError;
      }
    }
  }
  const seasonError =
    mode === 'create'
      ? matchSeasonError(matchForm.season.trim())
      : matchSeasonEditError(matchForm.season);
  if (seasonError) {
    return seasonError;
  }
  if (!Number.isInteger(matchForm.capacity) || matchForm.capacity < 1) {
    return '正式名额必须为正整数';
  }
  if (!Number.isInteger(matchForm.guestCapacity) || matchForm.guestCapacity < 0) {
    return '外挂名额不能为负数';
  }
  if (!Number.isInteger(matchForm.waitlistCapacity) || matchForm.waitlistCapacity < 0) {
    return '候补名额不能为负数';
  }
  if (
    matchForm.scoreHome !== null &&
    (!Number.isInteger(matchForm.scoreHome) || matchForm.scoreHome < 0)
  ) {
    return '主队比分必须为非负整数';
  }
  if (
    matchForm.scoreAway !== null &&
    (!Number.isInteger(matchForm.scoreAway) || matchForm.scoreAway < 0)
  ) {
    return '客队比分必须为非负整数';
  }
  return matchScorePairError(matchForm.scoreHome, matchForm.scoreAway);
}

function buildCreatePayload(): MatchCreate {
  const payload: MatchCreate = {
    title: matchForm.title.trim(),
    type: matchForm.type,
    startAt: fromPickerDate(matchForm.startAt)!.toISOString(),
    endAt: fromPickerDate(matchForm.endAt)!.toISOString(),
    venue: matchForm.venue.trim(),
    homeTeamName: matchForm.homeTeamName.trim(),
    awayTeamName: matchForm.awayTeamName.trim(),
    format: '8人制',
    competition: matchForm.competition.trim() || null,
    season: matchForm.season.trim(),
    capacity: matchForm.capacity,
    guestCapacity: matchForm.guestCapacity,
    waitlistCapacity: matchForm.waitlistCapacity,
    includeGuests: matchForm.includeGuests,
  };
  if (ourSideNeeded.value) {
    payload.ourSide = matchForm.ourSide;
  }
  if (matchForm.scoreHome !== null && matchForm.scoreAway !== null) {
    payload.scoreHome = matchForm.scoreHome;
    payload.scoreAway = matchForm.scoreAway;
  }
  return payload;
}

function buildUpdatePayload(version: number, currentSeason: string): MatchUpdate {
  const payload: MatchUpdate = {
    title: matchForm.title.trim(),
    startAt: fromPickerDate(matchForm.startAt)!.toISOString(),
    endAt: fromPickerDate(matchForm.endAt)!.toISOString(),
    venue: matchForm.venue.trim(),
    competition: matchForm.competition.trim() || null,
    homeTeamName: matchForm.homeTeamName.trim(),
    awayTeamName: matchForm.awayTeamName.trim(),
    capacity: matchForm.capacity,
    guestCapacity: matchForm.guestCapacity,
    waitlistCapacity: matchForm.waitlistCapacity,
    includeGuests: matchForm.includeGuests,
    version,
  };
  const season = matchForm.season.trim();
  if (season !== currentSeason) {
    payload.season = season;
  }
  if (deadlineTouched.signupDeadline && matchForm.signupDeadline) {
    payload.signupDeadline = fromPickerDate(matchForm.signupDeadline)!.toISOString();
  }
  if (deadlineTouched.cancelLock && matchForm.cancelLock) {
    payload.cancelLock = fromPickerDate(matchForm.cancelLock)!.toISOString();
  }
  return payload;
}

// ---------------------------------------------------------------- submit

async function submitMatch(): Promise<void> {
  if (matchDialog.submitting) {
    return;
  }
  const mode = matchDialog.mode;
  const validationError = validateMatchForm(mode);
  if (validationError) {
    await ElMessageBox.alert(validationError, mode === 'create' ? '无法创建比赛' : '无法保存比赛', {
      type: 'warning',
      confirmButtonText: '知道了',
    });
    return;
  }
  matchDialog.submitting = true;
  matchDialog.error = '';
  try {
    if (mode === 'create') {
      // 网络超时后重试沿用同一幂等键，避免服务端已落库却重复建赛。
      const idempotencyKey = matchSubmitKey ?? newIdempotencyKey();
      await api.post<MatchAdmin>('/matches', buildCreatePayload(), { idempotencyKey });
      matchSubmitKey = null;
      matchDialog.visible = false;
      status.value = '';
      type.value = '';
      season.value = '';
      dateRange.value = null;
      ElMessage.success('比赛已创建');
      await listFeed.refreshKey(filtersKey());
      void loadSeasons();
      return;
    }

    const target = matchDialog.match;
    if (!target) {
      return;
    }
    const detail = await fetchAuthoritative(target.id);
    const capacityError = matchCapacityError({
      capacity: matchForm.capacity,
      guestCapacity: matchForm.guestCapacity,
      confirmedCount: detail.confirmedCount,
      guestCount: detail.guestCount,
    });
    if (capacityError) {
      await ElMessageBox.alert(capacityError, '无法保存比赛', {
        type: 'warning',
        confirmButtonText: '知道了',
      });
      return;
    }
    await api.patch<MatchAdmin>(
      `/matches/${detail.id}`,
      buildUpdatePayload(detail.version, detail.season),
    );
    matchDialog.visible = false;
    ElMessage.success('比赛已更新');
    await listFeed.reload();
  } catch (caught) {
    await reportWriteError(caught, (message) => {
      matchDialog.error = message;
    });
  } finally {
    matchDialog.submitting = false;
  }
}

function statusChoicesFor(row: MatchAdmin): MatchStatusCommandOption[] {
  return matchStatusCommandOptions({
    currentStatus: row.status,
    canEditAny: canEdit.value,
    canChangeStatus: canStatus.value,
  });
}

const MANUAL_STATUS_TOGGLE = {
  toManual: {
    label: '转为手动',
    success: '已转为手动',
    confirm: (title: string) => `「${title}」转为手动后停止自动流转，状态需手动维护。确认？`,
  },
  toAutomatic: {
    label: '转为自动',
    success: '已转为自动',
    confirm: (title: string) => `「${title}」转为自动后，系统将按时间自动流转状态。确认？`,
  },
} as const;

function manualToggleCopy(row: MatchAdmin) {
  return row.manualStatus ? MANUAL_STATUS_TOGGLE.toAutomatic : MANUAL_STATUS_TOGGLE.toManual;
}

function manualToggleAvailable(row: MatchAdmin): boolean {
  return canStatus.value && matchManualToggleable(row.status);
}

function manualToggleLabel(row: MatchAdmin): string {
  return manualToggleCopy(row).label;
}

async function toggleManualStatus(row: MatchAdmin): Promise<void> {
  if (!manualToggleAvailable(row) || actionBusy.value !== null) {
    return;
  }
  const copy = manualToggleCopy(row);
  try {
    await ElMessageBox.confirm(copy.confirm(row.title), copy.label, {
      type: 'warning',
      confirmButtonText: '确认',
      cancelButtonText: '取消',
    });
  } catch {
    return;
  }
  await changeStatus(row, null, !row.manualStatus);
}

function statusItemDisabled(row: MatchAdmin, choice: MatchStatusCommandOption): boolean {
  return actionBusy.value !== null || choice.status === row.status || choice.disabled;
}

async function onStatusCommand(row: MatchAdmin, command: number | string): Promise<void> {
  const targetStatus = Number(command);
  if (targetStatus === MATCH_STATUS_POSTPONED) {
    await openSchedule(row, 'postpone');
    return;
  }
  if (targetStatus === MATCH_STATUS_CANCELLED) {
    openCancel(row);
    return;
  }
  await changeStatus(row, targetStatus);
}

function onMoreCommand(row: MatchAdmin, command: number | string): void {
  if (command === 'edit') {
    void openEdit(row);
    return;
  }
  if (command === 'reschedule') {
    void openSchedule(row, 'reschedule');
  }
}

async function deleteMatchRow(row: MatchAdmin): Promise<void> {
  if (!canStatus.value || actionBusy.value !== null) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      `删除「${row.title}」为伪删除：报名、考勤、事件、阵容、分组一并隐藏，比赛邀请失效，关联相册转为球队通用；统计下一轮汇总排除。确认删除？`,
      '删除比赛',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '返回' },
    );
  } catch {
    return;
  }
  actionBusy.value = `delete:${row.id}`;
  try {
    const detail = await fetchAuthoritative(row.id);
    await api.delete<{ deleted: boolean }>(
      `/matches/${detail.id}`,
      { version: detail.version },
      { idempotencyKey: newIdempotencyKey() },
    );
    ElMessage.success('比赛已删除');
    if (rows.value.length === 1 && page.value > 1) {
      await listFeed.setPage(page.value - 1);
    } else {
      await listFeed.reload();
    }
  } catch (caught) {
    await reportWriteError(caught);
  } finally {
    actionBusy.value = null;
  }
}

async function changeStatus(
  row: MatchAdmin,
  targetStatus: number | null,
  manualStatus?: boolean,
): Promise<void> {
  if (!canStatus.value || actionBusy.value !== null) {
    return;
  }
  const manualTarget = typeof manualStatus === 'boolean' ? manualStatus : null;
  actionBusy.value = `${manualTarget !== null ? 'manual' : 'status'}:${row.id}`;
  try {
    const detail = await fetchAuthoritative(row.id);
    if (manualTarget !== null) {
      if (!matchManualToggleable(detail.status)) {
        ElMessage.warning('当前状态不可切换自动/手动，请刷新后重试');
        await listFeed.reload();
        return;
      }
      if (detail.manualStatus !== row.manualStatus) {
        ElMessage.warning('比赛状态控制已被他人修改，请刷新后重试');
        await listFeed.reload();
        return;
      }
    }
    // 切换自动/手动（targetStatus=null）以刚读到的状态提交，避免期间自动流转后把状态回退。
    const payload: { status: number; version: number; manualStatus?: boolean } = {
      status: targetStatus ?? detail.status,
      version: detail.version,
      ...(manualTarget === null ? {} : { manualStatus: manualTarget }),
    };
    await api.post<MatchAdmin>(`/matches/${detail.id}/status`, payload, {
      idempotencyKey: newIdempotencyKey(),
    });
    ElMessage.success(
      manualTarget === null
        ? '比赛状态已更新'
        : (manualTarget ? MANUAL_STATUS_TOGGLE.toManual : MANUAL_STATUS_TOGGLE.toAutomatic).success,
    );
    await listFeed.reload();
  } catch (caught) {
    await reportWriteError(caught);
  } finally {
    actionBusy.value = null;
  }
}

async function submitSchedule(): Promise<void> {
  if (scheduleDialog.submitting) {
    return;
  }
  const startAt = fromPickerDate(scheduleForm.startAt);
  const endAt = fromPickerDate(scheduleForm.endAt);
  if (!startAt || !endAt) {
    scheduleDialog.error = '请选择开始与结束时间';
    return;
  }
  const scheduleError = matchScheduleError(startAt.toISOString(), endAt.toISOString());
  if (scheduleError) {
    scheduleDialog.error = scheduleError;
    return;
  }
  const target = scheduleDialog.match;
  if (!target) {
    return;
  }
  scheduleDialog.submitting = true;
  scheduleDialog.error = '';
  try {
    const detail = await fetchAuthoritative(target.id);
    const mode = scheduleDialog.mode;
    if (mode === 'postpone' && !matchPostponable(detail.status)) {
      scheduleDialog.error = '当前状态不可延期。';
      await listFeed.reload();
      return;
    }
    if (mode === 'reschedule' && !matchReschedulable(detail.status)) {
      scheduleDialog.error = '仅已延期比赛可重新排期。';
      await listFeed.reload();
      return;
    }
    await api.post<MatchAdmin>(
      `/matches/${detail.id}/${mode === 'postpone' ? 'postpone' : 'reschedule'}`,
      {
        startAt: startAt.toISOString(),
        endAt: endAt.toISOString(),
        version: detail.version,
      },
      { idempotencyKey: newIdempotencyKey() },
    );
    scheduleDialog.visible = false;
    ElMessage.success(mode === 'postpone' ? '比赛已延期' : '比赛已重新排期');
    await listFeed.reload();
  } catch (caught) {
    await reportWriteError(caught, (message) => {
      scheduleDialog.error = message;
    });
  } finally {
    scheduleDialog.submitting = false;
  }
}

async function submitCancel(): Promise<void> {
  if (cancelDialog.submitting) {
    return;
  }
  const reason = cancelForm.reason.trim();
  if (!reason) {
    cancelDialog.error = '请输入取消原因';
    return;
  }
  if (reason.length > 200) {
    cancelDialog.error = '取消原因不能超过 200 字';
    return;
  }
  const target = cancelDialog.match;
  if (!target) {
    return;
  }
  // 先置位再弹确认框，避免快速双击弹出多个二次确认。
  cancelDialog.submitting = true;
  try {
    await ElMessageBox.confirm(`确认取消「${target.title}」？取消后全部报名将作废。`, '二次确认', {
      type: 'warning',
      confirmButtonText: '确认取消',
      cancelButtonText: '保留比赛',
    });
  } catch {
    cancelDialog.submitting = false;
    return;
  }
  cancelDialog.error = '';
  try {
    const detail = await fetchAuthoritative(target.id);
    if (!matchCancellable(detail.status)) {
      cancelDialog.error = '当前状态不可取消。';
      await listFeed.reload();
      return;
    }
    await api.post<MatchAdmin>(
      `/matches/${detail.id}/cancel`,
      { reason, version: detail.version },
      { idempotencyKey: newIdempotencyKey() },
    );
    cancelDialog.visible = false;
    ElMessage.success('比赛已取消');
    await listFeed.reload();
  } catch (caught) {
    await reportWriteError(caught, (message) => {
      cancelDialog.error = message;
    });
  } finally {
    cancelDialog.submitting = false;
  }
}

onMounted(() => {
  void listFeed.reload();
});
onMounted(loadSeasons);
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h2>比赛管理</h2>
        <p class="muted">创建与维护赛程；状态重置会停止自动流转，延期后需重新排期。</p>
      </div>
      <el-button v-if="canCreate" type="primary" @click="openCreate">新建比赛</el-button>
    </div>

    <el-alert
      v-if="error"
      class="page-error"
      type="error"
      :title="error"
      :closable="false"
      show-icon
    >
      <el-button size="small" @click="listFeed.reload()">重试</el-button>
    </el-alert>

    <div class="toolbar">
      <el-select
        v-model="status"
        class="status-filter"
        placeholder="全部状态"
        clearable
        @change="onFilterChange"
      >
        <el-option
          v-for="option in statusOptions"
          :key="option.value"
          :label="option.text"
          :value="option.value"
        />
      </el-select>
      <el-select
        v-model="type"
        class="type-filter"
        placeholder="全部类型"
        clearable
        @change="onFilterChange"
      >
        <el-option
          v-for="option in typeOptions"
          :key="option.value"
          :label="option.text"
          :value="option.value"
        />
      </el-select>
      <el-select
        v-model="season"
        class="season-filter"
        placeholder="全部赛季"
        filterable
        clearable
        @change="onFilterChange"
      >
        <el-option label="全部赛季" value="" />
        <el-option v-for="option in seasons" :key="option" :label="option" :value="option" />
      </el-select>
      <el-date-picker
        v-model="dateRange"
        class="date-filter"
        type="daterange"
        value-format="YYYY-MM-DD"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        clearable
        @change="onFilterChange"
      />
      <el-button :disabled="!hasActiveFilters" @click="resetFilters">清空条件</el-button>
    </div>

    <el-table
      ref="tableRef"
      v-loading="loading"
      :data="rows"
      empty-text="暂无比赛"
      stripe
      :default-sort="{ prop: 'startAt', order: 'descending' }"
      @sort-change="onSortChange"
    >
      <el-table-column label="ID" prop="id" width="80" />
      <el-table-column label="赛季" prop="season" width="90" sortable="custom" />
      <el-table-column label="场次" prop="seasonMatchNo" width="100" sortable="custom">
        <template #default="{ row }">{{ row.seasonMatchNo }}</template>
      </el-table-column>
      <el-table-column label="比赛" prop="title" min-width="200" />
      <el-table-column label="类型" prop="type" width="110" sortable="custom">
        <template #default="{ row }">{{ matchTypeText(row.type) }}</template>
      </el-table-column>
      <el-table-column label="开始时间" prop="startAt" min-width="170" sortable="custom">
        <template #default="{ row }">{{ formatDateTime(row.startAt) }}</template>
      </el-table-column>
      <el-table-column label="结束时间" prop="endAt" min-width="170" sortable="custom">
        <template #default="{ row }">{{ formatDateTime(row.endAt) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)" effect="light">
            {{ matchStatusText(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="创建方式" width="110">
        <template #default="{ row }">
          {{ matchCreationMethodText(row.createdBy) }}
        </template>
      </el-table-column>
      <el-table-column label="状态控制" width="100">
        <template #default="{ row }">
          {{ row.manualStatus ? '手动' : '自动' }}
        </template>
      </el-table-column>
      <el-table-column label="报名（正式/外挂/候补）" min-width="180">
        <template #default="{ row }">
          {{ row.confirmedCount }} / {{ row.guestCount }} / {{ row.waitlistCount }}
        </template>
      </el-table-column>
      <el-table-column label="场地" prop="venue" min-width="150" />
      <el-table-column label="创建时间" prop="createdAt" min-width="170">
        <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column
        v-if="canCreate || canEdit || canStatus || canViewRoster"
        label="操作"
        width="250"
        fixed="right"
      >
        <template #default="{ row }">
          <div class="row-actions">
            <el-button
              v-if="canViewRoster"
              link
              type="primary"
              size="small"
              @click="openRoster(row)"
            >
              名单
            </el-button>
            <el-dropdown
              v-if="canStatus || canEdit"
              trigger="click"
              @command="onStatusCommand(row, $event)"
            >
              <el-button link type="primary" size="small" :disabled="actionBusy !== null">
                状态
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item
                    v-for="choice in statusChoicesFor(row)"
                    :key="choice.status"
                    :command="choice.status"
                    :disabled="statusItemDisabled(row, choice)"
                    :title="choice.disabled ? choice.reason : undefined"
                  >
                    {{ choice.label }}
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <el-dropdown
              v-if="canEdit"
              trigger="click"
              placement="bottom-end"
              @command="onMoreCommand(row, $event)"
            >
              <el-button link type="primary" size="small" :disabled="actionBusy !== null">
                更多
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="edit" :disabled="actionBusy !== null">
                    编辑
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="matchReschedulable(row.status)"
                    command="reschedule"
                    :disabled="actionBusy !== null"
                  >
                    重新排期
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <el-button
              v-if="manualToggleAvailable(row)"
              link
              type="primary"
              size="small"
              :disabled="actionBusy !== null"
              @click="toggleManualStatus(row)"
            >
              {{ manualToggleLabel(row) }}
            </el-button>
            <el-button
              v-if="canStatus"
              link
              type="danger"
              size="small"
              :disabled="actionBusy !== null"
              @click="deleteMatchRow(row)"
            >
              删除
            </el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div class="table-footer">
      <el-pagination
        :current-page="page"
        :page-size="pageSize"
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>

    <el-dialog v-model="matchDialog.visible" :title="matchDialogTitle" width="640px">
      <el-form label-width="96px">
        <el-form-item label="比赛名称">
          <el-input
            v-model="matchForm.title"
            maxlength="128"
            show-word-limit
            placeholder="例如 橙队VS兰队"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-if="matchDialog.mode === 'create'" v-model="matchForm.type" class="full">
            <el-option
              v-for="item in matchTypeOptions"
              :key="item.value"
              :label="item.text"
              :value="item.value"
            />
          </el-select>
          <span v-else>{{ matchTypeText(matchForm.type) }}（创建后不可修改）</span>
        </el-form-item>
        <el-form-item label="赛制">
          <span>8 人制</span>
        </el-form-item>
        <el-form-item label="开始时间">
          <el-date-picker
            v-model="matchForm.startAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="开始时间"
            class="full"
            @change="onMatchScheduleChange"
          />
        </el-form-item>
        <el-form-item label="结束时间">
          <el-date-picker
            v-model="matchForm.endAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="结束时间"
            class="full"
            @change="onMatchScheduleChange"
          />
        </el-form-item>
        <template v-if="matchDialog.mode === 'edit'">
          <el-form-item label="报名截止">
            <el-date-picker
              v-model="matchForm.signupDeadline"
              type="datetime"
              format="YYYY-MM-DD HH:mm"
              placeholder="报名截止时间"
              class="full"
              :clearable="false"
              @change="deadlineTouched.signupDeadline = true"
            />
          </el-form-item>
          <el-form-item label="锁定时间">
            <el-date-picker
              v-model="matchForm.cancelLock"
              type="datetime"
              format="YYYY-MM-DD HH:mm"
              placeholder="报名锁定时间"
              class="full"
              :clearable="false"
              @change="deadlineTouched.cancelLock = true"
            />
          </el-form-item>
          <el-form-item>
            <span v-if="deadlineSettingsLoaded" class="muted small">
              默认按系统设置的开赛前一天时刻推导；调整开始时间时未手动修改的字段会自动重算，手动修改后以填写为准。
            </span>
            <span v-else class="muted small">
              调整开始/结束时间后，未手动修改的报名截止与锁定将在保存时按系统设置自动重算；手动修改后以填写为准。
            </span>
          </el-form-item>
        </template>
        <el-form-item label="场地">
          <el-input v-model="matchForm.venue" maxlength="128" placeholder="比赛场地" />
        </el-form-item>
        <el-form-item label="赛事">
          <el-input
            v-model="matchForm.competition"
            maxlength="64"
            placeholder="可选，例如 春季联赛"
          />
        </el-form-item>
        <el-form-item label="主队">
          <el-input v-model="matchForm.homeTeamName" maxlength="64" placeholder="主队名称" />
        </el-form-item>
        <el-form-item label="客队">
          <el-input v-model="matchForm.awayTeamName" maxlength="64" placeholder="客队名称" />
        </el-form-item>
        <el-form-item v-if="ourSideNeeded" label="我方主客">
          <el-radio-group v-model="matchForm.ourSide" :disabled="matchDialog.mode === 'edit'">
            <el-radio :value="0">主队</el-radio>
            <el-radio :value="1">客队</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-else-if="matchDialog.mode === 'edit'" label="我方主客">
          <span class="muted">—（队内/训练赛无主客）</span>
        </el-form-item>
        <el-form-item label="赛季">
          <el-input
            v-model="matchForm.season"
            class="season-input"
            maxlength="4"
            placeholder="如 2026"
          />
          <span v-if="matchDialog.mode === 'edit'" class="muted small season-hint">
            改赛季会按新赛季重算场次编号，累计场次编号不变
          </span>
        </el-form-item>
        <el-form-item label="正式名额">
          <el-input-number
            v-model="matchForm.capacity"
            :min="1"
            :max="65535"
            controls-position="right"
          />
          <span class="muted small">总名额 {{ totalCapacity }}（正式 + 外挂）</span>
        </el-form-item>
        <el-form-item label="外挂名额">
          <el-input-number
            v-model="matchForm.guestCapacity"
            :min="0"
            :max="65535"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="候补名额">
          <el-input-number
            v-model="matchForm.waitlistCapacity"
            :min="0"
            :max="65535"
            controls-position="right"
          />
        </el-form-item>
        <el-form-item label="含外挂">
          <el-switch v-model="matchForm.includeGuests" />
        </el-form-item>
        <el-form-item v-if="matchDialog.mode === 'edit' && matchDialog.match" label="已确认">
          <span class="muted small">
            正式 {{ matchDialog.match.confirmedCount }} 人 / 外挂
            {{ matchDialog.match.guestCount }} 人；名额不得低于已确认人数。
          </span>
        </el-form-item>
        <el-form-item
          v-if="matchDialog.mode === 'edit' && matchDialog.match?.status === MATCH_STATUS_POSTPONED"
          label="状态"
        >
          <span class="muted small">编辑不会改变比赛状态；恢复报名请使用重新排期。</span>
        </el-form-item>
        <el-form-item v-if="matchDialog.mode === 'create'" label="比分">
          <div class="score-inputs">
            <el-input-number
              v-model="matchForm.scoreHome"
              :min="0"
              :max="255"
              :precision="0"
              :value-on-clear="null"
              controls-position="right"
            />
            <span>:</span>
            <el-input-number
              v-model="matchForm.scoreAway"
              :min="0"
              :max="255"
              :precision="0"
              :value-on-clear="null"
              controls-position="right"
            />
          </div>
        </el-form-item>
        <el-form-item v-else label="比分">
          <span class="muted small"
            >比分请到事件/比分页录入；有进球/乌龙事件时按事件推导；编辑不会改动比分。</span
          >
        </el-form-item>
      </el-form>
      <p v-if="matchDialog.error" class="dialog-error">{{ matchDialog.error }}</p>
      <template #footer>
        <el-button @click="matchDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="matchDialog.submitting" @click="submitMatch">
          {{ matchDialog.mode === 'create' ? '创建比赛' : '保存修改' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="scheduleDialog.visible"
      :title="scheduleDialog.mode === 'postpone' ? '延期比赛' : '重新排期'"
      width="480px"
    >
      <el-alert
        type="info"
        :closable="false"
        show-icon
        :title="
          scheduleDialog.mode === 'postpone'
            ? '延期后状态变为已延期；报名截止与取消锁定按新时间重算，需重新排期后恢复报名。'
            : '重新排期后状态恢复为报名中；报名截止与取消锁定按新时间重算。'
        "
      />
      <el-form label-width="96px">
        <el-form-item label="开始时间">
          <el-date-picker
            v-model="scheduleForm.startAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="开始时间"
            class="full"
          />
        </el-form-item>
        <el-form-item label="结束时间">
          <el-date-picker
            v-model="scheduleForm.endAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="结束时间"
            class="full"
          />
        </el-form-item>
      </el-form>
      <p v-if="scheduleDialog.error" class="dialog-error">{{ scheduleDialog.error }}</p>
      <template #footer>
        <el-button @click="scheduleDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="scheduleDialog.submitting" @click="submitSchedule">
          {{ scheduleDialog.mode === 'postpone' ? '确认延期' : '确认重新排期' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="cancelDialog.visible" title="取消比赛" width="480px">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="`确认取消「${cancelDialog.match?.title ?? '该比赛'}」？取消后将作废全部报名，报名记录保留但不再有效。`"
      />
      <el-form label-width="96px">
        <el-form-item label="取消原因">
          <el-input
            v-model="cancelForm.reason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="取消原因（将记入审计）"
          />
        </el-form-item>
      </el-form>
      <p v-if="cancelDialog.error" class="dialog-error">{{ cancelDialog.error }}</p>
      <template #footer>
        <el-button @click="cancelDialog.visible = false">返回</el-button>
        <el-button type="danger" :loading="cancelDialog.submitting" @click="submitCancel">
          确认取消
        </el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="rosterDrawer.visible" title="比赛名单" size="560px">
      <div v-if="rosterDrawer.match" class="roster-head">
        <span class="muted small">
          {{ rosterDrawer.match.title }} · 正式 {{ rosterCounts.formal }} /
          {{ rosterDrawer.match.capacity }} · 外挂 {{ rosterCounts.guest }} /
          {{ rosterDrawer.match.guestCapacity }} · 候补 {{ rosterCounts.waitlist }} /
          {{ rosterDrawer.match.waitlistCapacity }}
        </span>
        <el-button
          v-if="canAddRegistration && matchRegistrationAddable(rosterDrawer.match.status)"
          type="primary"
          size="small"
          :disabled="rosterDrawer.loading"
          @click="openAddRegistration"
        >
          补录球员
        </el-button>
      </div>
      <el-alert
        v-if="rosterDrawer.error"
        class="page-error"
        type="error"
        :title="rosterDrawer.error"
        :closable="false"
        show-icon
      >
        <el-button
          size="small"
          @click="rosterDrawer.match && loadRoster(rosterDrawer.match.id)"
        >
          重试
        </el-button>
      </el-alert>
      <el-table
        v-loading="rosterDrawer.loading"
        :data="pagedRosterRows"
        empty-text="暂无报名"
        stripe
      >
        <el-table-column label="姓名" min-width="110">
          <template #default="{ row }">{{ row.player.name }}</template>
        </el-table-column>
        <el-table-column label="号码" width="70">
          <template #default="{ row }">{{ row.player.jersey ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="位置" width="90">
          <template #default="{ row }">{{ positionText(row.player.position) }}</template>
        </el-table-column>
        <el-table-column label="类型" width="70">
          <template #default="{ row }">{{ playerTypeText(row.type) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="registrationStatusTag(row.status)" effect="light" size="small">
              {{ REGISTRATION_STATUS_TEXT[row.status] ?? row.statusLabel }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="报名时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.registeredAt) }}</template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <el-pagination
          :current-page="rosterPage"
          :page-size="rosterPageSize"
          background
          layout="total, sizes, prev, pager, next"
          :total="rosterRows.length"
          :page-sizes="[10, 20, 50, 100]"
          @current-change="onRosterPageChange"
          @size-change="onRosterSizeChange"
        />
      </div>
    </el-drawer>

    <el-dialog v-model="addRegistrationDialog.visible" title="补录球员报名" width="480px">
      <div v-loading="addRegistrationDialog.loading">
        <el-form label-width="80px">
          <el-form-item label="球员">
            <el-select
              v-model="addRegistrationDialog.playerId"
              filterable
              placeholder="选择本队正式球员"
              style="width: 100%"
            >
              <el-option
                v-for="player in addRegistrationDialog.players"
                :key="player.id"
                :value="player.id"
                :label="playerLabel(player)"
              />
            </el-select>
          </el-form-item>
        </el-form>
        <p class="muted small">
          仅可选择本队正式且账号正常的球员；已确认与候补球员不会列出。补录不受报名截止时间限制，名额满时自动进入候补。
        </p>
        <p v-if="addRegistrationDialog.error" class="dialog-error">
          {{ addRegistrationDialog.error }}
        </p>
      </div>
      <template #footer>
        <el-button @click="addRegistrationDialog.visible = false">取消</el-button>
        <el-button
          type="primary"
          :disabled="addRegistrationDialog.playerId === null"
          :loading="addRegistrationDialog.submitting"
          @click="submitAddRegistration"
        >
          补录
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.page-head {
  margin-bottom: 16px;
}

.toolbar {
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.type-filter {
  width: 140px;
}

.season-filter {
  width: 140px;
}

.date-filter {
  width: 280px;
}

.season-input {
  width: 120px;
}

.season-hint {
  margin-left: 8px;
}

.score-inputs {
  display: flex;
  align-items: center;
  gap: 8px;
}

.roster-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
</style>
