<script setup lang="ts">
import type { QueryParams } from '@yunhefc/api-client';
import {
  describeError,
  newIdempotencyKey,
  resolveWriteConflict,
  writeConflict,
} from '@yunhefc/api-client';
import { ACTIVITY_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type {
  ActivityAdmin,
  ActivitySignupRow,
  ActivityStatus,
  ActivityType,
  Page,
  PlayerAdmin,
} from '@yunhefc/shared';
import {
  activityStatusCanTransit,
  activityStatusDisabledReason,
  activityStatusTone,
  creatorDisplayText,
  formatDateTime,
  playerLabel,
} from '@yunhefc/shared';
import { usePagedFeed } from '@yunhefc/shared/use-paged-feed';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';

import { api } from '../api/client';
import { fromPickerDate, shanghaiDayAt, toPickerDate } from '../features/time/picker';
import {
  ACTIVITY_DEFAULT_CAPACITY,
  ACTIVITY_IMAGE_COUNT_ERROR,
  ACTIVITY_IMAGE_MAX_COUNT,
  ACTIVITY_IMAGE_UPLOAD_ERROR,
  ACTIVITY_STATUS_OPTIONS,
  ACTIVITY_TYPE_OPTIONS,
  activityFormError,
  activityStatusText,
  activityTypeText,
  validateActivityImage,
} from '../features/activity/form';
import {
  buildAddSignupRequest,
  loadConfirmedPlayerIds,
  rosterPageForNewSignup,
} from '../features/activity/add-signup';
import { collectAllPages } from '../features/paging/collect-pages';
import { pickSignupCandidates } from '../features/players/candidates';
import { useSessionStore } from '../stores/session';

type ActivityDialogMode = 'create' | 'edit';

interface ActivityFormState {
  title: string;
  type: ActivityType;
  startAt: Date | null;
  endAt: Date | null;
  signupDeadline: Date | null;
  capacity: number;
  familyAllowed: boolean;
  costPerPerson: string;
  location: string;
  description: string;
  locationImageKeys: string[];
}

interface ActivityPayload {
  title: string;
  type: ActivityType;
  startAt: string;
  endAt: string | null;
  signupDeadline: string;
  capacity: number;
  familyAllowed: boolean;
  costPerPerson: number | null;
  location: string;
  locationImageKeys: string[];
  description: string | null;
  version?: number;
}

interface ActivityImageUploadView {
  objectKey: string;
  signedUrl: string;
}

const TWO_HOURS_MS = 2 * 60 * 60 * 1000;
const STATUS_OPEN: ActivityStatus = 0;
const STATUS_CLOSED: ActivityStatus = 1;
const STATUS_FINISHED: ActivityStatus = 2;
const STATUS_CANCELLED: ActivityStatus = 3;

const session = useSessionStore();
const canManage = computed(() => hasPermission(session.permissions, ACTIVITY_MANAGE_ANY));

const typeFilter = ref('');
const statusFilter = ref('');
const dateRange = ref<[string, string] | null>(null);

/** 筛选 token：key 变更触发清空重取；fetchPage 读 live 筛选。 */
function filtersKey(): string {
  return `${typeFilter.value}|${statusFilter.value}|${dateRange.value ? dateRange.value.join('~') : ''}`;
}

const listFeed = usePagedFeed<ActivityAdmin>({
  fetchPage: ({ page, pageSize }) => {
    const query: QueryParams = { page, pageSize };
    if (!isBlank(typeFilter.value)) {
      query.type = Number(typeFilter.value);
    }
    if (!isBlank(statusFilter.value)) {
      query.status = Number(statusFilter.value);
    }
    if (dateRange.value) {
      query.startDate = dateRange.value[0];
      query.endDate = dateRange.value[1];
    }
    return api.get<Page<ActivityAdmin>>('/activities', { query });
  },
  initialKey: filtersKey(),
  errorText: '加载失败，请稍后重试',
});
const { items: rows, total, page, pageSize, loading, error } = listFeed;

const hasActiveFilters = computed(
  () => !isBlank(typeFilter.value) || !isBlank(statusFilter.value) || dateRange.value !== null,
);

/** el-select 清空后可能回写 undefined/null，统一视为未选择。 */
function isBlank(value: unknown): boolean {
  return value === '' || value === null || value === undefined;
}

const activityDialog = reactive({
  visible: false,
  mode: 'create' as ActivityDialogMode,
  submitting: false,
  error: '',
  activity: null as ActivityAdmin | null,
});
const activityForm = reactive<ActivityFormState>(defaultActivityForm());
const imageInput = ref<HTMLInputElement | null>(null);
const imagePreviews = ref<string[]>([]);
const imageUploading = ref(false);
const imageProgress = ref<number | null>(null);
const pendingImageIndex = ref<number | null>(null);
const localPreviewUrls = new Set<string>();
let imageUploadSeq = 0;
let activitySubmitKey: string | null = null;

const cancelDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  activity: null as ActivityAdmin | null,
});
const cancelReason = ref('');

const rosterDrawer = reactive({
  visible: false,
  activity: null as ActivityAdmin | null,
  busy: false,
});
const rosterFeed = usePagedFeed<ActivitySignupRow>({
  fetchPage: ({ key, page, pageSize }) =>
    api.get<Page<ActivitySignupRow>>(`/activities/${Number(key)}/signups`, {
      query: { page, pageSize },
    }),
  errorText: '名单加载失败，请稍后重试',
});
const {
  items: rosterRows,
  total: rosterTotal,
  page: rosterPage,
  pageSize: rosterPageSize,
  loading: rosterLoading,
  error: rosterError,
} = rosterFeed;

const actionBusy = ref<string | null>(null);

const addSignupDialog = reactive({
  visible: false,
  loading: false,
  submitting: false,
  error: '',
  playerId: null as number | null,
  withFamily: false,
  familyNote: '',
  players: [] as PlayerAdmin[],
});

const activityDialogTitle = computed(() =>
  activityDialog.mode === 'create' ? '创建活动' : '编辑活动',
);

function defaultActivityForm(): ActivityFormState {
  const startAt = toPickerDate(shanghaiDayAt(1, 18).toISOString())!;
  return {
    title: '',
    type: 0,
    startAt,
    endAt: new Date(startAt.getTime() + TWO_HOURS_MS),
    signupDeadline: new Date(startAt.getTime() - TWO_HOURS_MS),
    capacity: ACTIVITY_DEFAULT_CAPACITY,
    familyAllowed: false,
    costPerPerson: '',
    location: '',
    description: '',
    locationImageKeys: [],
  };
}

/** 仅接受后端/图片代理现签的 http(s) URL；mock 对象键回落空态。 */
function displayableImageUrl(url: string | null | undefined): string {
  return typeof url === 'string' && /^https?:\/\//i.test(url) ? url : '';
}

function signupText(row: ActivityAdmin): string {
  return `${row.signupCount} / ${row.capacity}`;
}

function revokeLocalPreviews(): void {
  for (const url of localPreviewUrls) {
    URL.revokeObjectURL(url);
  }
  localPreviewUrls.clear();
}

function resetImageState(): void {
  imageUploadSeq += 1;
  revokeLocalPreviews();
  imagePreviews.value = [];
  imageUploading.value = false;
  imageProgress.value = null;
  pendingImageIndex.value = null;
}

function fillForm(activity: ActivityAdmin): void {
  activityForm.title = activity.title;
  activityForm.type = activity.type;
  activityForm.startAt = toPickerDate(activity.startAt);
  activityForm.endAt = toPickerDate(activity.endAt);
  activityForm.signupDeadline = toPickerDate(activity.signupDeadline);
  activityForm.capacity = activity.capacity;
  activityForm.familyAllowed = activity.familyAllowed;
  activityForm.costPerPerson =
    activity.costPerPerson === null ? '' : activity.costPerPerson.toFixed(2);
  activityForm.location = activity.location;
  activityForm.description = activity.description ?? '';
  activityForm.locationImageKeys = [...activity.locationImageKeys];
  imagePreviews.value = activity.locationImageUrls.map(displayableImageUrl);
}

function onFilterChange(): void {
  void listFeed.refreshKey(filtersKey());
}

function resetFilters(): void {
  typeFilter.value = '';
  statusFilter.value = '';
  dateRange.value = null;
  void listFeed.refreshKey(filtersKey());
}

function onPageChange(next: number): void {
  void listFeed.setPage(next);
}

function onSizeChange(next: number): void {
  void listFeed.setPageSize(next);
}

async function fetchAuthoritative(id: number): Promise<ActivityAdmin> {
  return api.get<ActivityAdmin>(`/activities/${id}`);
}

// ---------------------------------------------------------------- image

function pickImage(): void {
  if (!imageUploading.value) {
    imageInput.value?.click();
  }
}

function removeImage(index: number): void {
  const localUrl = imagePreviews.value[index];
  if (localUrl?.startsWith('blob:')) {
    URL.revokeObjectURL(localUrl);
    localPreviewUrls.delete(localUrl);
  }
  imagePreviews.value.splice(index, 1);
  activityForm.locationImageKeys.splice(index, 1);
}

function alertImageError(message: string): Promise<unknown> {
  return ElMessageBox.alert(message, '无法上传图片', {
    type: 'warning',
    confirmButtonText: '知道了',
  }).catch(() => undefined);
}

async function onImageChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const files = Array.from(input.files ?? []);
  input.value = '';
  if (files.length === 0) {
    return;
  }
  const used = Math.max(activityForm.locationImageKeys.length, imagePreviews.value.length);
  const remaining = ACTIVITY_IMAGE_MAX_COUNT - used;
  if (files.length > remaining) {
    await alertImageError(ACTIVITY_IMAGE_COUNT_ERROR);
    return;
  }
  for (const file of files) {
    const invalid = validateActivityImage(file);
    if (invalid) {
      await alertImageError(invalid);
      return;
    }
  }

  const seq = ++imageUploadSeq;
  imageUploading.value = true;
  try {
    for (const file of files) {
      if (seq !== imageUploadSeq || !(await uploadActivityImage(file, seq))) {
        return;
      }
    }
  } finally {
    if (seq === imageUploadSeq) {
      imageUploading.value = false;
      imageProgress.value = null;
      pendingImageIndex.value = null;
    }
  }
}

/** 上传单张并落位预览；失败返回 false 并弹窗提示，已成功的图片保留。 */
async function uploadActivityImage(file: File, seq: number): Promise<boolean> {
  const localUrl = URL.createObjectURL(file);
  localPreviewUrls.add(localUrl);
  const pendingIndex = imagePreviews.value.length;
  imagePreviews.value.push(localUrl);
  imageProgress.value = 0;
  pendingImageIndex.value = pendingIndex;
  try {
    const body = new FormData();
    body.append('file', file);
    const uploaded = await api.postForm<ActivityImageUploadView>('/files/activity-image', body, {
      onUploadProgress: (percent) => {
        if (seq === imageUploadSeq) {
          imageProgress.value = percent;
        }
      },
    });
    if (seq !== imageUploadSeq) {
      return false;
    }
    activityForm.locationImageKeys.push(uploaded.objectKey);
    if (displayableImageUrl(uploaded.signedUrl)) {
      URL.revokeObjectURL(localUrl);
      localPreviewUrls.delete(localUrl);
      imagePreviews.value[pendingIndex] = uploaded.signedUrl;
    }
    return true;
  } catch (caught) {
    if (seq !== imageUploadSeq) {
      return false;
    }
    imagePreviews.value.splice(pendingIndex, 1);
    URL.revokeObjectURL(localUrl);
    localPreviewUrls.delete(localUrl);
    await alertImageError(describeError(caught, ACTIVITY_IMAGE_UPLOAD_ERROR));
    return false;
  }
}

// ---------------------------------------------------------------- dialogs

function openCreate(): void {
  if (!canManage.value) {
    return;
  }
  Object.assign(activityForm, defaultActivityForm());
  resetImageState();
  activityDialog.mode = 'create';
  activityDialog.activity = null;
  activityDialog.error = '';
  activitySubmitKey = newIdempotencyKey();
  activityDialog.visible = true;
}

async function openEdit(row: ActivityAdmin): Promise<void> {
  if (!canManage.value || actionBusy.value !== null) {
    return;
  }
  actionBusy.value = `edit:${row.id}`;
  try {
    const detail = await fetchAuthoritative(row.id);
    resetImageState();
    fillForm(detail);
    activityDialog.mode = 'edit';
    activityDialog.activity = detail;
    activityDialog.error = '';
    activityDialog.visible = true;
  } catch (caught) {
    ElMessage.error(describeError(caught, '活动详情加载失败'));
  } finally {
    actionBusy.value = null;
  }
}

async function openCopy(row: ActivityAdmin): Promise<void> {
  if (!canManage.value || actionBusy.value !== null) {
    return;
  }
  actionBusy.value = `copy:${row.id}`;
  try {
    const detail = await fetchAuthoritative(row.id);
    resetImageState();
    fillForm(detail);
    activityDialog.mode = 'create';
    activityDialog.activity = null;
    activityDialog.error = '';
    activitySubmitKey = newIdempotencyKey();
    activityDialog.visible = true;
  } catch (caught) {
    ElMessage.error(describeError(caught, '活动详情加载失败'));
  } finally {
    actionBusy.value = null;
  }
}

function closeActivityDialog(): void {
  activityDialog.visible = false;
  revokeLocalPreviews();
}

/** 写操作统一错误口径：冲突分类与刷新交 resolveWriteConflict（activity 域），UX 关对话框+toast。 */
async function reportWriteError(
  caught: unknown,
  inlineError?: (message: string) => void,
): Promise<void> {
  const conflict = await resolveWriteConflict(caught, 'activity', () => listFeed.reload());
  if (conflict) {
    activityDialog.visible = false;
    cancelDialog.visible = false;
    ElMessage.error(
      conflict.kind === 'version'
        ? '已被他人修改，请刷新后重试'
        : describeError(caught, '活动状态已变更，请刷新后重试'),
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

// ---------------------------------------------------------------- submit

function buildPayload(version?: number): ActivityPayload {
  const startAt = fromPickerDate(activityForm.startAt)!;
  const endAt = fromPickerDate(activityForm.endAt);
  const signupDeadline = fromPickerDate(activityForm.signupDeadline)!;
  const cost = activityForm.costPerPerson.trim();
  const payload: ActivityPayload = {
    title: activityForm.title.trim(),
    type: activityForm.type,
    startAt: startAt.toISOString(),
    endAt: endAt ? endAt.toISOString() : null,
    signupDeadline: signupDeadline.toISOString(),
    capacity: activityForm.capacity,
    familyAllowed: activityForm.familyAllowed,
    costPerPerson: cost ? Number(cost) : null,
    location: activityForm.location.trim(),
    locationImageKeys: [...activityForm.locationImageKeys],
    description: activityForm.description.trim() || null,
  };
  if (version !== undefined) {
    payload.version = version;
  }
  return payload;
}

async function submitActivity(): Promise<void> {
  if (activityDialog.submitting || imageUploading.value) {
    if (imageUploading.value) {
      ElMessage.warning('图片上传中，请稍候');
    }
    return;
  }
  const validationError = activityFormError(activityForm);
  if (validationError) {
    activityDialog.error = validationError;
    return;
  }
  activityDialog.submitting = true;
  activityDialog.error = '';
  try {
    if (activityDialog.mode === 'create') {
      const idempotencyKey = activitySubmitKey ?? newIdempotencyKey();
      await api.post<ActivityAdmin>('/activities', buildPayload(), { idempotencyKey });
      activitySubmitKey = null;
      activityDialog.visible = false;
      revokeLocalPreviews();
      ElMessage.success('活动已创建');
      await listFeed.reloadFromFirst();
      return;
    }

    const target = activityDialog.activity;
    if (!target) {
      return;
    }
    const detail = await fetchAuthoritative(target.id);
    await api.patch<ActivityAdmin>(`/activities/${detail.id}`, buildPayload(detail.version), {
      idempotencyKey: newIdempotencyKey(),
    });
    activityDialog.visible = false;
    revokeLocalPreviews();
    ElMessage.success('活动已更新');
    await listFeed.reload();
  } catch (caught) {
    // 编辑态乐观锁冲突先尝试载入最新版本回填表单（writeConflict 只分类、不自动刷新）。
    const conflict = writeConflict(caught, 'activity');
    if (conflict?.kind === 'version' && activityDialog.mode === 'edit') {
      const target = activityDialog.activity;
      if (target) {
        try {
          const latest = await fetchAuthoritative(target.id);
          activityDialog.activity = latest;
          activityDialog.error = '已被他人修改，已载入最新版本，请确认后再次保存。';
          await listFeed.reload();
          return;
        } catch {
          // 拉取失败时按通用冲突处理。
        }
      }
    }
    await reportWriteError(caught, (message) => {
      activityDialog.error = message;
    });
  } finally {
    activityDialog.submitting = false;
  }
}

// ---------------------------------------------------------------- status

/** 状态动作按 ACT-10 共享合法集判定（P-110/P-111/P-114）。 */
function canTransit(row: ActivityAdmin, target: ActivityStatus): boolean {
  return activityStatusCanTransit(row.status, target);
}

function canOpenSignup(row: ActivityAdmin): boolean {
  return canTransit(row, STATUS_OPEN);
}

function canCloseSignup(row: ActivityAdmin): boolean {
  return canTransit(row, STATUS_CLOSED);
}

function canFinish(row: ActivityAdmin): boolean {
  return canTransit(row, STATUS_FINISHED);
}

function canCancel(row: ActivityAdmin): boolean {
  return canTransit(row, STATUS_CANCELLED);
}

async function changeStatus(row: ActivityAdmin, target: ActivityStatus): Promise<void> {
  if (!canManage.value || actionBusy.value !== null) {
    return;
  }
  actionBusy.value = `status:${row.id}`;
  try {
    const detail = await fetchAuthoritative(row.id);
    await api.post<ActivityAdmin>(
      `/activities/${detail.id}/status`,
      { status: target, version: detail.version },
      { idempotencyKey: newIdempotencyKey() },
    );
    ElMessage.success('活动状态已更新');
    await listFeed.reload();
  } catch (caught) {
    await reportWriteError(caught);
  } finally {
    actionBusy.value = null;
  }
}

async function deleteActivityRow(row: ActivityAdmin): Promise<void> {
  if (!canManage.value || actionBusy.value !== null) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      `删除「${row.title}」为伪删除：报名与活动图片一并隐藏，关联账本流水保留但清空活动关联，关联相册转为球队通用；不可恢复。确认删除？`,
      '删除活动',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '返回' },
    );
  } catch {
    return;
  }
  actionBusy.value = `delete:${row.id}`;
  try {
    const detail = await fetchAuthoritative(row.id);
    await api.delete<{ deleted: boolean }>(
      `/activities/${detail.id}`,
      { version: detail.version },
      { idempotencyKey: newIdempotencyKey() },
    );
    ElMessage.success('活动已删除');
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

function openCancel(row: ActivityAdmin): void {
  if (!canManage.value || !canCancel(row)) {
    return;
  }
  cancelDialog.activity = row;
  cancelReason.value = '';
  cancelDialog.error = '';
  cancelDialog.visible = true;
}

type RowAction = 'open' | 'close' | 'finish' | 'cancel';

function onRowCommand(row: ActivityAdmin, command: RowAction): void {
  switch (command) {
    case 'open':
      void changeStatus(row, STATUS_OPEN);
      return;
    case 'close':
      void changeStatus(row, STATUS_CLOSED);
      return;
    case 'finish':
      void changeStatus(row, STATUS_FINISHED);
      return;
    case 'cancel':
      openCancel(row);
      return;
  }
}

async function submitCancel(): Promise<void> {
  if (cancelDialog.submitting) {
    return;
  }
  const reason = cancelReason.value.trim();
  if (reason.length > 255) {
    cancelDialog.error = '取消原因不能超过 255 字';
    return;
  }
  const target = cancelDialog.activity;
  if (!target) {
    return;
  }
  cancelDialog.submitting = true;
  cancelDialog.error = '';
  try {
    const detail = await fetchAuthoritative(target.id);
    await api.post<ActivityAdmin>(
      `/activities/${detail.id}/status`,
      { status: STATUS_CANCELLED, version: detail.version, ...(reason ? { reason } : {}) },
      { idempotencyKey: newIdempotencyKey() },
    );
    cancelDialog.visible = false;
    ElMessage.success('活动已取消');
    await listFeed.reload();
  } catch (caught) {
    await reportWriteError(caught, (message) => {
      cancelDialog.error = message;
    });
  } finally {
    cancelDialog.submitting = false;
  }
}

// ---------------------------------------------------------------- roster

function openRoster(row: ActivityAdmin): void {
  rosterDrawer.activity = row;
  rosterDrawer.visible = true;
  // 换活动清空重取；同活动重开回第 1 页强制刷新（与旧重置口径一致）。
  void rosterFeed.refreshKey(String(row.id));
}

function onRosterPageChange(next: number): void {
  void rosterFeed.setPage(next);
}

function onRosterSizeChange(next: number): void {
  void rosterFeed.setPageSize(next);
}

/** 名单写操作后的公共刷新：列表与活动计数；失败不覆盖写操作结果。 */
async function refreshAfterRosterWrite(activityId: number): Promise<void> {
  await listFeed.reload();
  try {
    rosterDrawer.activity = await fetchAuthoritative(activityId);
  } catch {
    // 写操作已成功；头部计数刷新失败不影响名单结果。
  }
}

async function refreshRosterAfterConflict(activity: ActivityAdmin): Promise<void> {
  try {
    await rosterFeed.reload();
  } catch {
    // 冲突刷新失败不覆盖原始冲突提示。
  }
  try {
    await refreshAfterRosterWrite(activity.id);
  } catch {
    // 同上。
  }
}

async function removeSignup(row: ActivitySignupRow): Promise<void> {
  const activity = rosterDrawer.activity;
  if (!activity || rosterDrawer.busy) {
    return;
  }
  try {
    await ElMessageBox.confirm(`确认移除「${row.playerName}」的报名？`, '移除报名', {
      type: 'warning',
      confirmButtonText: '移除',
      cancelButtonText: '返回',
    });
  } catch {
    return;
  }
  rosterDrawer.busy = true;
  try {
    const result = await api.delete<{ removed: boolean }>(
      `/activities/${activity.id}/signups/${row.id}`,
      undefined,
      { idempotencyKey: newIdempotencyKey() },
    );
    ElMessage.success(result.removed ? '报名已移除' : '该报名已不存在');
    try {
      if (rosterRows.value.length === 1 && rosterPage.value > 1) {
        await rosterFeed.setPage(rosterPage.value - 1);
      } else {
        await rosterFeed.reload();
      }
      await refreshAfterRosterWrite(activity.id);
    } catch {
      ElMessage.warning('报名已处理，但名单刷新失败，请手动刷新');
    }
  } catch (caught) {
    await reportWriteError(caught);
  } finally {
    rosterDrawer.busy = false;
  }
}

const canAddSignup = computed(() => {
  const status = rosterDrawer.activity?.status;
  return canManage.value && (status === STATUS_OPEN || status === STATUS_CLOSED);
});

async function loadAddSignupCandidates(activity: ActivityAdmin): Promise<void> {
  const [players, confirmedIds] = await Promise.all([
    collectAllPages((page, pageSize) =>
      api.get<Page<PlayerAdmin>>('/players', {
        query: { type: 1, status: 1, page, pageSize },
      }),
    ),
    loadConfirmedPlayerIds((page, pageSize) =>
      api.get<Page<ActivitySignupRow>>(`/activities/${activity.id}/signups`, {
        query: { page, pageSize },
      }),
    ),
  ]);
  addSignupDialog.players = pickSignupCandidates(players, confirmedIds);
  if (
    addSignupDialog.playerId !== null &&
    !addSignupDialog.players.some((player) => player.id === addSignupDialog.playerId)
  ) {
    addSignupDialog.playerId = null;
  }
}

async function openAddSignup(): Promise<void> {
  const activity = rosterDrawer.activity;
  if (!activity) {
    return;
  }
  addSignupDialog.visible = true;
  addSignupDialog.error = '';
  addSignupDialog.playerId = null;
  addSignupDialog.withFamily = false;
  addSignupDialog.familyNote = '';
  addSignupDialog.players = [];
  addSignupDialog.loading = true;
  try {
    await loadAddSignupCandidates(activity);
  } catch (caught) {
    addSignupDialog.error = describeError(caught, '球员列表加载失败');
  } finally {
    addSignupDialog.loading = false;
  }
}

async function reportAddSignupError(
  activity: ActivityAdmin,
  caught: unknown,
): Promise<void> {
  const conflict = await resolveWriteConflict(caught, 'activity', () =>
    refreshRosterAfterConflict(activity),
  );
  if (conflict) {
    try {
      await loadAddSignupCandidates(activity);
    } catch {
      // 候选刷新失败不覆盖冲突提示。
    }
  }
  addSignupDialog.error = describeError(caught, '补录失败，请稍后重试');
}

async function submitAddSignup(): Promise<void> {
  const activity = rosterDrawer.activity;
  if (!activity || addSignupDialog.playerId === null || addSignupDialog.submitting) {
    return;
  }
  const withFamily = activity.familyAllowed && addSignupDialog.withFamily;
  const payload = buildAddSignupRequest(
    addSignupDialog.playerId,
    withFamily,
    addSignupDialog.familyNote,
  );
  addSignupDialog.submitting = true;
  addSignupDialog.error = '';
  try {
    await api.post(`/activities/${activity.id}/signups`, payload, {
      idempotencyKey: newIdempotencyKey(),
    });
  } catch (caught) {
    // 写失败：冲突时刷新名单/计数/候选，避免下次重试仍看到陈旧数据。
    await reportAddSignupError(activity, caught);
    addSignupDialog.submitting = false;
    return;
  }
  ElMessage.success('已补录报名');
  addSignupDialog.visible = false;
  try {
    // 名单按报名时间升序，补录行在末页，直接跳转避免仍停留在原页看不到新人。
    const targetPage = rosterPageForNewSignup(rosterTotal.value, rosterPageSize.value);
    if (targetPage !== rosterPage.value) {
      await rosterFeed.setPage(targetPage);
    } else {
      await rosterFeed.reload();
    }
    await refreshAfterRosterWrite(activity.id);
  } catch {
    // 补录已成功；刷新失败不能按补录失败提示，否则重试会得到 40916。
    ElMessage.warning('已补录报名，但名单刷新失败，请手动刷新');
  } finally {
    addSignupDialog.submitting = false;
  }
}

onMounted(() => {
  void listFeed.reload();
});
onBeforeUnmount(() => {
  revokeLocalPreviews();
});
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h2>活动管理</h2>
        <p class="muted">组织聚餐、年会等队内活动；报名中与报名截止可互转，已结束可重新开放、已取消可恢复为报名中/报名截止，需要重新组织时也可用复制。</p>
      </div>
      <el-button v-if="canManage" type="primary" @click="openCreate">新建活动</el-button>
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
        v-model="typeFilter"
        class="type-filter"
        placeholder="全部类型"
        clearable
        @change="onFilterChange"
      >
        <el-option
          v-for="option in ACTIVITY_TYPE_OPTIONS"
          :key="option.value"
          :label="option.text"
          :value="String(option.value)"
        />
      </el-select>
      <el-select
        v-model="statusFilter"
        class="status-filter"
        placeholder="全部状态"
        clearable
        @change="onFilterChange"
      >
        <el-option
          v-for="option in ACTIVITY_STATUS_OPTIONS"
          :key="option.value"
          :label="option.text"
          :value="option.value"
        />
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

    <el-table v-loading="loading" :data="rows" empty-text="暂无活动" stripe>
      <el-table-column label="活动名" prop="title" min-width="180" />
      <el-table-column label="类型" width="100">
        <template #default="{ row }">{{ activityTypeText(row.type) }}</template>
      </el-table-column>
      <el-table-column label="活动时间" min-width="170">
        <template #default="{ row }">{{ formatDateTime(row.startAt) }}</template>
      </el-table-column>
      <el-table-column label="报名截止" min-width="170">
        <template #default="{ row }">{{ formatDateTime(row.signupDeadline) }}</template>
      </el-table-column>
      <el-table-column label="人数" width="110">
        <template #default="{ row }">{{ signupText(row) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <span class="status-tag" :class="`status-tag--${activityStatusTone(row.status)}`">
            {{ activityStatusText(row.status) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="创建人" width="120">
        <template #default="{ row }">
          {{ creatorDisplayText({ name: row.createdByName, userId: row.createdBy }) }}
        </template>
      </el-table-column>
      <el-table-column label="操作" width="330" fixed="right">
        <template #default="{ row }">
          <div class="row-actions">
            <el-button link type="primary" size="small" @click="openRoster(row)">名单</el-button>
            <template v-if="canManage">
              <el-button
                link
                type="primary"
                size="small"
                :disabled="actionBusy !== null"
                @click="openCopy(row)"
              >
                复制
              </el-button>
              <el-button
                link
                type="primary"
                size="small"
                :disabled="actionBusy !== null"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-dropdown trigger="click" @command="onRowCommand(row, $event)">
                <el-button link type="primary" size="small" :disabled="actionBusy !== null">
                  状态
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item
                      command="open"
                      :disabled="actionBusy !== null || !canOpenSignup(row)"
                      :title="activityStatusDisabledReason(row.status,STATUS_OPEN)"
                    >
                      报名中
                    </el-dropdown-item>
                    <el-dropdown-item
                      command="close"
                      :disabled="actionBusy !== null || !canCloseSignup(row)"
                      :title="activityStatusDisabledReason(row.status,STATUS_CLOSED)"
                    >
                      报名截止
                    </el-dropdown-item>
                    <el-dropdown-item
                      command="finish"
                      :disabled="actionBusy !== null || !canFinish(row)"
                      :title="activityStatusDisabledReason(row.status,STATUS_FINISHED)"
                    >
                      已结束
                    </el-dropdown-item>
                    <el-dropdown-item
                      command="cancel"
                      :disabled="actionBusy !== null || !canCancel(row)"
                      :title="activityStatusDisabledReason(row.status,STATUS_CANCELLED)"
                    >
                      取消
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button
                link
                type="danger"
                size="small"
                :disabled="actionBusy !== null"
                @click="deleteActivityRow(row)"
              >
                删除
              </el-button>
            </template>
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

    <el-dialog
      v-model="activityDialog.visible"
      :title="activityDialogTitle"
      width="640px"
      @closed="closeActivityDialog"
    >
      <el-form label-width="96px">
        <el-form-item label="活动名称">
          <el-input
            v-model="activityForm.title"
            maxlength="128"
            show-word-limit
            placeholder="例如 冬季聚餐"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="activityForm.type" class="full">
            <el-option
              v-for="option in ACTIVITY_TYPE_OPTIONS"
              :key="option.value"
              :label="option.text"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="活动时间">
          <el-date-picker
            v-model="activityForm.startAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="活动时间"
            class="full"
          />
        </el-form-item>
        <el-form-item label="结束时间">
          <el-date-picker
            v-model="activityForm.endAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="可选"
            class="full"
            clearable
          />
        </el-form-item>
        <el-form-item label="报名截止">
          <el-date-picker
            v-model="activityForm.signupDeadline"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="报名截止"
            class="full"
          />
        </el-form-item>
        <el-form-item label="总人数上限">
          <el-input-number
            v-model="activityForm.capacity"
            :min="1"
            :max="65535"
            :value-on-clear="ACTIVITY_DEFAULT_CAPACITY"
            controls-position="right"
            placeholder="50"
          />
          <span class="muted small">默认 50；只计报名人数，不含家属，不可留空。</span>
        </el-form-item>
        <el-form-item label="是否携带家属">
          <el-switch v-model="activityForm.familyAllowed" />
          <span class="muted small">开启后报名人才可选择携带家属；默认关闭。</span>
        </el-form-item>
        <el-form-item label="人均消费">
          <el-input
            v-model="activityForm.costPerPerson"
            class="cost-input"
            maxlength="11"
            placeholder="可选，如 88.50"
          >
            <template #prefix>¥</template>
          </el-input>
        </el-form-item>
        <el-form-item label="活动地址">
          <el-input v-model="activityForm.location" maxlength="128" placeholder="活动地址" />
        </el-form-item>
        <el-form-item label="场地环境">
          <div class="image-field">
            <div class="image-grid">
              <div v-for="slot in ACTIVITY_IMAGE_MAX_COUNT" :key="slot" class="image-slot">
                <template v-if="imagePreviews[slot - 1] !== undefined">
                  <div class="image-slot__box">
                    <el-image
                      v-if="imagePreviews[slot - 1]"
                      :src="imagePreviews[slot - 1]"
                      fit="cover"
                      class="image-preview"
                    />
                    <div v-else class="image-placeholder">图片加载中</div>
                    <div v-if="pendingImageIndex === slot - 1" class="image-progress">
                      <el-progress
                        type="circle"
                        :percentage="imageProgress ?? 0"
                        :width="52"
                        :stroke-width="6"
                      />
                    </div>
                  </div>
                  <el-button
                    link
                    type="danger"
                    size="small"
                    :disabled="imageUploading"
                    @click="removeImage(slot - 1)"
                  >
                    移除
                  </el-button>
                </template>
                <button
                  v-else
                  type="button"
                  class="image-upload-slot"
                  :aria-label="`上传第 ${slot} 张场地环境图片`"
                  :disabled="imageUploading"
                  @click="pickImage"
                >
                  <span class="image-upload-slot__plus">+</span>
                  <span>上传图片</span>
                </button>
              </div>
            </div>
            <div class="image-actions">
              <input
                ref="imageInput"
                type="file"
                accept="image/jpeg,image/png,image/webp"
                multiple
                hidden
                @change="onImageChange"
              />
              <span class="muted small">
                JPG/PNG/WebP，单张不超过 5MB，最多 {{ ACTIVITY_IMAGE_MAX_COUNT }} 张
              </span>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="活动详情">
          <el-input
            v-model="activityForm.description"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="可选"
          />
        </el-form-item>
        <el-form-item
          v-if="activityDialog.mode === 'edit' && activityDialog.activity"
          label="当前状态"
        >
          <span class="muted small">
            {{ activityStatusText(activityDialog.activity.status) }}；任意状态均可编辑，编辑不改变状态。
          </span>
        </el-form-item>
      </el-form>
      <p v-if="activityDialog.error" class="dialog-error">{{ activityDialog.error }}</p>
      <template #footer>
        <el-button @click="activityDialog.visible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="activityDialog.submitting"
          :disabled="imageUploading"
          @click="submitActivity"
        >
          {{ activityDialog.mode === 'create' ? '创建活动' : '保存修改' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="cancelDialog.visible" title="取消活动" width="480px">
      <el-form label-width="96px">
        <el-form-item label="取消原因">
          <el-input
            v-model="cancelReason"
            type="textarea"
            :rows="3"
            maxlength="255"
            show-word-limit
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

    <el-drawer v-model="rosterDrawer.visible" title="活动名单" size="560px">
      <div v-if="rosterDrawer.activity" class="roster-head">
        <span class="muted small">
          {{ rosterDrawer.activity.title }} · 有效报名 {{ rosterDrawer.activity.signupCount }}
          / {{ rosterDrawer.activity.capacity }}
        </span>
        <el-button v-if="canAddSignup" size="small" type="primary" @click="openAddSignup">
          + 补录球员
        </el-button>
      </div>
      <el-alert
        v-if="rosterError"
        class="page-error"
        type="error"
        :title="rosterError"
        :closable="false"
        show-icon
      >
        <el-button size="small" @click="rosterFeed.reload()">重试</el-button>
      </el-alert>
      <el-table
        v-loading="rosterLoading"
        :data="rosterRows"
        empty-text="暂无报名"
        stripe
      >
        <el-table-column label="姓名" prop="playerName" min-width="110" />
        <el-table-column label="号码" width="70">
          <template #default="{ row }">{{ row.playerNo ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="携带家属" width="90">
          <template #default="{ row }">{{ row.withFamily ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column label="家属备注" prop="familyNote" min-width="120">
          <template #default="{ row }">{{ row.familyNote || '—' }}</template>
        </el-table-column>
        <el-table-column label="报名时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.signedUpAt) }}</template>
        </el-table-column>
        <el-table-column v-if="canManage" label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="danger"
              size="small"
              :disabled="rosterDrawer.busy"
              @click="removeSignup(row)"
            >
              移除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <el-pagination
          :current-page="rosterPage"
          :page-size="rosterPageSize"
          background
          layout="total, sizes, prev, pager, next"
          :total="rosterTotal"
          :page-sizes="[10, 20, 50, 100]"
          @current-change="onRosterPageChange"
          @size-change="onRosterSizeChange"
        />
      </div>
    </el-drawer>

    <el-dialog v-model="addSignupDialog.visible" title="补录球员报名" width="480px">
      <div v-loading="addSignupDialog.loading">
        <el-select
          v-model="addSignupDialog.playerId"
          filterable
          placeholder="选择本队正式球员"
          style="width: 100%"
          :no-data-text="'没有可补录的球员'"
        >
          <el-option
            v-for="player in addSignupDialog.players"
            :key="player.id"
            :value="player.id"
            :label="playerLabel(player)"
          />
        </el-select>
        <div v-if="rosterDrawer.activity?.familyAllowed" class="family-fields">
          <el-switch v-model="addSignupDialog.withFamily" active-text="携带家属" />
          <el-input
            v-model="addSignupDialog.familyNote"
            maxlength="255"
            show-word-limit
            placeholder="家属备注（可选，如「带老婆孩子 2 人」）"
            :disabled="!addSignupDialog.withFamily"
          />
        </div>
        <p class="hint">
          仅可补录本队正式且账号正常的球员；报名中/报名截止可补录，满员时拒绝，不受报名截止时间限制。
        </p>
        <p v-if="addSignupDialog.error" class="dialog-error">{{ addSignupDialog.error }}</p>
      </div>
      <template #footer>
        <el-button @click="addSignupDialog.visible = false">取消</el-button>
        <el-button
          type="primary"
          :disabled="addSignupDialog.playerId === null"
          :loading="addSignupDialog.submitting"
          @click="submitAddSignup"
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
  width: 130px;
}

.status-filter {
  width: 140px;
}

.date-filter {
  width: 280px;
}

.cost-input {
  width: 180px;
}

.image-field {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.image-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(110px, 1fr));
  gap: 12px;
}

.image-slot {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.image-slot__box {
  position: relative;
}

.image-progress {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  background: rgb(255 255 255 / 72%);
}

.image-progress :deep(.el-progress__text) {
  font-size: 12px !important;
}

.image-upload-slot {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  width: 100%;
  aspect-ratio: 4 / 3;
  padding: 0;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
  background: #fafafa;
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  cursor: pointer;
}

.image-upload-slot:hover:not(:disabled) {
  border-color: var(--el-color-primary);
  color: var(--el-color-primary);
}

.image-upload-slot:disabled {
  cursor: not-allowed;
}

.image-upload-slot__plus {
  font-size: 20px;
  line-height: 1;
}

.image-preview {
  width: 100%;
  aspect-ratio: 4 / 3;
  border-radius: 6px;
  background: #f5f7fa;
}

.image-placeholder {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  aspect-ratio: 4 / 3;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
  color: var(--el-text-color-placeholder);
  font-size: 12px;
}

.image-actions {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.roster-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.family-fields {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 12px;
}
</style>
