<script setup lang="ts">
import type { QueryParams } from '@yunhefc/api-client';
import { ERROR_CODES, describeError, isApiError, newIdempotencyKey } from '@yunhefc/api-client';
import { PLAYER_EDIT_ANY, USER_APPROVE_ANY, hasPermission } from '@yunhefc/permissions';
import type { Page, PlayerAdmin } from '@yunhefc/shared';
import {
  ADMIN_ROLE_CODE,
  AVATAR_UPLOAD_ERROR,
  PLAYER_STATUS_TEXT,
  PLAYER_TYPE,
  PLAYER_TYPE_TEXT,
  POSITION_TEXT,
  SKILL_LEVELS,
  avatarPlaceholder,
  compressAvatar,
  isDisplayableAvatarUrl,
  normalizePlayerPositions,
  phoneError,
  playerApprovable,
  playerConvertible,
  playerDemotable,
  playerDisableable,
  playerProfileError,
  playerRestorable,
  playerSort,
  playerStatusText,
  playerStatusTone,
  playerTypeText,
  playerTypeTone,
  positionText,
  skillAriaLabel,
  skillLevelText,
  validateAvatarFile,
} from '@yunhefc/shared';
import { usePagedFeed } from '@yunhefc/shared/use-paged-feed';
import type { TableInstance } from 'element-plus';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue';

import { api } from '../api/client';
import SkillStars from '../components/SkillStars.vue';
import {
  DEFAULT_PLAYER_SKILL,
  buildPlayerCreateRequest,
  playerCreateError,
} from '../features/players/create';
import { buildPlayerDemoteRequest, playerDemoteError } from '../features/players/demote';
import { buildPlayerRestoreRequest, playerRestoreError } from '../features/players/restore';
import { useSessionStore } from '../stores/session';

interface PlayerFilters {
  name: string;
  region: string;
  type: string | undefined;
  admin: string | undefined;
  status: string | undefined;
  position: string | undefined;
  skillLevel: string | undefined;
}

interface AvatarUploadView {
  objectKey: string;
  signedUrl: string;
}

interface PlayerProfilePayload {
  name: string;
  jersey?: number;
  region: string;
  remark: string;
  position: number;
  secondaryPosition: number | null;
  thirdPosition: number | null;
  skill: number;
  avatarUrl?: string;
}

const POSITION_CODES = [0, 1, 2, 3];
const DEMOTE_NOTICE =
  '将移除正式球员角色并授予外挂角色（保留自定义角色），球衣号保留但不占正式号码；不再进入球队页与排行榜，后续报名占外挂名额且不可候补；历史数据与既有报名不改写。';
const TYPE_OPTIONS = Object.entries(PLAYER_TYPE_TEXT).map(([value, label]) => ({
  value,
  label,
}));
const CREATE_TYPE_OPTIONS = Object.entries(PLAYER_TYPE_TEXT)
  .map(([value, label]) => ({ value: Number(value), label }))
  .sort((a, b) => b.value - a.value);
const STATUS_OPTIONS = Object.entries(PLAYER_STATUS_TEXT).map(([value, label]) => ({
  value,
  label,
}));

const session = useSessionStore();
const canEdit = computed(() => hasPermission(session.permissions, PLAYER_EDIT_ANY));
const canApprove = computed(() => hasPermission(session.permissions, USER_APPROVE_ANY));

const sort = ref('jersey:asc');
const failedAvatars = reactive(new Set<number>());
const tableRef = ref<TableInstance>();
const filters = reactive<PlayerFilters>(emptyFilters());
const actionBusy = ref<string | null>(null);

/** 弹窗代际守卫：关闭/切换后，旧请求的响应不得写回新弹窗。 */
function dialogGuard() {
  let sequence = 0;
  return {
    open: () => {
      sequence += 1;
      return sequence;
    },
    current: () => sequence,
    isCurrent: (value: number) => value === sequence,
  };
}

const createGuard = dialogGuard();
const editGuard = dialogGuard();
const phoneGuard = dialogGuard();
const disableGuard = dialogGuard();
const demoteGuard = dialogGuard();
const restoreGuard = dialogGuard();

/** 筛选 token：key 变更触发清空重取；fetchPage 读 live 筛选。 */
function filtersKey(): string {
  return [
    filters.name.trim(),
    filters.region.trim(),
    filters.type ?? '',
    filters.admin ?? '',
    filters.status ?? '',
    filters.position ?? '',
    filters.skillLevel ?? '',
    sort.value,
  ].join('|');
}

const listFeed = usePagedFeed<PlayerAdmin>({
  fetchPage: ({ page, pageSize }) => {
    const query: QueryParams = {
      sort: sort.value,
      page,
      pageSize,
    };
    if (filters.name.trim()) {
      query.name = filters.name.trim();
    }
    if (filters.region.trim()) {
      query.region = filters.region.trim();
    }
    if (filters.type !== undefined && filters.type !== '') {
      query.type = Number(filters.type);
    }
    if (filters.admin !== undefined && filters.admin !== '') {
      query.admin = filters.admin === 'true';
    }
    if (filters.status !== undefined && filters.status !== '') {
      query.status = Number(filters.status);
    }
    if (filters.position !== undefined && filters.position !== '') {
      query.position = Number(filters.position);
    }
    if (filters.skillLevel !== undefined && filters.skillLevel !== '') {
      query.skillLevel = Number(filters.skillLevel);
    }
    return api.get<Page<PlayerAdmin>>('/players', { query });
  },
  initialKey: filtersKey(),
  errorText: '加载失败，请稍后重试',
});
const { items: rows, total, page, pageSize, loading, error } = listFeed;
// 新一页数据提交后，重试此前加载失败的头像。
watch(rows, () => {
  failedAvatars.clear();
});

const createDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
});

function emptyCreateForm() {
  return {
    phone: '',
    password: '',
    type: 1,
    name: '',
    jersey: null as number | null,
    region: '',
    remark: '',
    position: 1,
    secondaryPosition: null as number | null,
    thirdPosition: null as number | null,
    skill: DEFAULT_PLAYER_SKILL,
  };
}

const createForm = reactive(emptyCreateForm());

const editDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  player: null as PlayerAdmin | null,
});
const editForm = reactive({
  name: '',
  jersey: null as number | null,
  region: '',
  remark: '',
  position: 0,
  secondaryPosition: null as number | null,
  thirdPosition: null as number | null,
  skill: 3,
});
const avatarInput = ref<HTMLInputElement | null>(null);
const avatarUploading = ref(false);
const avatarFileError = ref('');
const avatarUploadError = ref('');
const avatarObjectKey = ref<string | null>(null);
const avatarPreview = ref('');
const previewBroken = ref(false);
let localPreviewUrl: string | null = null;
/** 弹窗关闭/切换球员后，迟到的压缩或上传结果不得写回当前表单。 */
let avatarUploadSeq = 0;

const phoneDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  player: null as PlayerAdmin | null,
});
const phoneForm = reactive({ phone: '' });

const disableDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  player: null as PlayerAdmin | null,
});
const disableForm = reactive({ reason: '' });

const demoteDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  player: null as PlayerAdmin | null,
});
const demoteForm = reactive({ reason: '' });

const restoreDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  player: null as PlayerAdmin | null,
});
const restoreForm = reactive({
  type: 1,
  password: '',
  reason: '',
  name: '',
  jersey: null as number | null,
  region: '',
  remark: '',
  position: 1,
  secondaryPosition: null as number | null,
  thirdPosition: null as number | null,
  skill: DEFAULT_PLAYER_SKILL,
});

function emptyFilters(): PlayerFilters {
  return {
    name: '',
    region: '',
    type: undefined,
    admin: undefined,
    status: undefined,
    position: undefined,
    skillLevel: undefined,
  };
}

function avatarSrc(row: PlayerAdmin): string | null {
  return isDisplayableAvatarUrl(row.avatarUrl) ? row.avatarUrl : null;
}

function markAvatarFailed(id: number): void {
  failedAvatars.add(id);
}

function search(): void {
  void listFeed.refreshKey(filtersKey());
}

/** 审核/转正/转外挂/注销会改变账号状态；在状态筛选下回到第 1 页，避免请求越界页。 */
async function reloadAfterStatusChange(): Promise<void> {
  if (filters.status !== undefined && filters.status !== '') {
    await listFeed.reloadFromFirst();
    return;
  }
  await listFeed.reload();
}

function resetFilters(): void {
  Object.assign(filters, emptyFilters());
  sort.value = 'jersey:asc';
  tableRef.value?.clearSort();
  void listFeed.refreshKey(filtersKey());
}

function onSortChange({
  prop,
  order,
}: {
  prop: string | null;
  order: 'ascending' | 'descending' | null;
}): void {
  sort.value = playerSort(prop, order);
  void listFeed.refreshKey(filtersKey());
}

function onPageChange(next: number): void {
  void listFeed.setPage(next);
}

function onSizeChange(next: number): void {
  void listFeed.setPageSize(next);
}

// ---------------------------------------------------------------- avatar

function revokeLocalPreview(): void {
  if (localPreviewUrl) {
    URL.revokeObjectURL(localPreviewUrl);
    localPreviewUrl = null;
  }
}

function resetAvatarState(player: PlayerAdmin | null): void {
  avatarUploadSeq += 1;
  revokeLocalPreview();
  avatarObjectKey.value = null;
  avatarPreview.value = player && isDisplayableAvatarUrl(player.avatarUrl) ? player.avatarUrl : '';
  previewBroken.value = false;
  avatarUploading.value = false;
  avatarFileError.value = '';
  avatarUploadError.value = '';
}

function pickAvatar(): void {
  if (!avatarUploading.value) {
    avatarInput.value?.click();
  }
}

async function onAvatarChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  const player = editDialog.player;
  if (!file || !player || player.userId == null) {
    return;
  }
  avatarFileError.value = '';
  avatarUploadError.value = '';
  const invalid = validateAvatarFile(file);
  if (invalid) {
    avatarFileError.value = invalid;
    return;
  }

  const uploadSeq = ++avatarUploadSeq;
  avatarUploading.value = true;
  avatarObjectKey.value = null;
  try {
    const compressed = await compressAvatar(file);
    if (uploadSeq !== avatarUploadSeq) {
      return;
    }
    revokeLocalPreview();
    localPreviewUrl = URL.createObjectURL(compressed);
    avatarPreview.value = localPreviewUrl;
    previewBroken.value = false;

    const body = new FormData();
    body.append('file', compressed);
    const uploaded = await api.postForm<AvatarUploadView>(`/players/${player.id}/avatar`, body);
    if (uploadSeq !== avatarUploadSeq) {
      return;
    }
    avatarObjectKey.value = uploaded.objectKey;
  } catch {
    if (uploadSeq !== avatarUploadSeq) {
      return;
    }
    avatarUploadError.value = AVATAR_UPLOAD_ERROR;
    revokeLocalPreview();
    avatarPreview.value = isDisplayableAvatarUrl(player.avatarUrl) ? player.avatarUrl : '';
    previewBroken.value = false;
  } finally {
    if (uploadSeq === avatarUploadSeq) {
      avatarUploading.value = false;
    }
  }
}

// ---------------------------------------------------------------- create

function openCreate(): void {
  if (!canEdit.value) {
    return;
  }
  createGuard.open();
  Object.assign(createForm, emptyCreateForm());
  createDialog.error = '';
  createDialog.submitting = false;
  createDialog.visible = true;
}

function normalizeFormPositions(form: {
  position: number;
  secondaryPosition: number | null;
  thirdPosition: number | null;
}): void {
  const positions = normalizePlayerPositions(
    form.position,
    form.secondaryPosition,
    form.thirdPosition,
  );
  form.secondaryPosition = positions.secondary;
  form.thirdPosition = positions.third;
}

async function submitCreate(): Promise<void> {
  if (createDialog.submitting) {
    return;
  }
  const validationError = playerCreateError(createForm);
  if (validationError) {
    createDialog.error = validationError;
    return;
  }
  const seq = createGuard.current();
  createDialog.submitting = true;
  createDialog.error = '';
  try {
    await api.post<PlayerAdmin>('/players', buildPlayerCreateRequest(createForm), {
      idempotencyKey: newIdempotencyKey(),
    });
    if (!createGuard.isCurrent(seq)) {
      void listFeed.reloadFromFirst();
      return;
    }
    createDialog.visible = false;
    ElMessage.success('球员已添加');
    await listFeed.reloadFromFirst();
  } catch (caught) {
    if (!createGuard.isCurrent(seq)) {
      return;
    }
    if (isApiError(caught) && caught.code === ERROR_CODES.PHONE_EXISTS) {
      createDialog.error = '手机号已注册';
    } else if (isApiError(caught) && caught.code === ERROR_CODES.DUPLICATE_JERSEY) {
      createDialog.error = '正式球员号码冲突，请修改号码';
    } else {
      createDialog.error = describeError(caught, '添加失败，请稍后重试');
    }
  } finally {
    if (createGuard.isCurrent(seq)) {
      createDialog.submitting = false;
    }
  }
}

// ---------------------------------------------------------------- edit

/** 保证第一/第二/第三位置互异且第三位置依赖第二位置。 */
function onPositionChange(): void {
  normalizeFormPositions(editForm);
}

function openEdit(row: PlayerAdmin): void {
  if (!canEdit.value) {
    return;
  }
  editGuard.open();
  editDialog.player = row;
  editDialog.error = '';
  editDialog.submitting = false;
  editForm.name = row.name;
  editForm.jersey = row.jersey ?? null;
  editForm.region = row.region ?? '';
  editForm.remark = row.remark ?? '';
  editForm.position = row.position;
  editForm.secondaryPosition = row.secondaryPosition ?? null;
  editForm.thirdPosition = row.thirdPosition ?? null;
  normalizeFormPositions(editForm);
  editForm.skill = row.skill;
  resetAvatarState(row);
  editDialog.visible = true;
}

async function submitEdit(): Promise<void> {
  if (editDialog.submitting || avatarUploading.value) {
    return;
  }
  const player = editDialog.player;
  if (!player) {
    return;
  }
  if (player.jersey != null && editForm.jersey === null) {
    editDialog.error = '号码不能清空；留空不会修改原号码';
    return;
  }
  const validationError = playerProfileError(editForm);
  if (validationError) {
    editDialog.error = validationError;
    return;
  }
  const seq = editGuard.current();
  editDialog.submitting = true;
  editDialog.error = '';
  try {
    const payload: PlayerProfilePayload = {
      name: editForm.name.trim(),
      region: editForm.region.trim(),
      remark: editForm.remark.trim(),
      position: editForm.position,
      secondaryPosition: editForm.secondaryPosition,
      thirdPosition: editForm.thirdPosition,
      skill: editForm.skill,
    };
    if (editForm.jersey !== null) {
      payload.jersey = editForm.jersey;
    }
    if (avatarObjectKey.value) {
      payload.avatarUrl = avatarObjectKey.value;
    }
    await api.patch<PlayerAdmin>(`/players/${player.id}`, payload);
    if (!editGuard.isCurrent(seq)) {
      void listFeed.reload();
      return;
    }
    editDialog.visible = false;
    ElMessage.success('球员已更新');
    await listFeed.reload();
  } catch (caught) {
    if (!editGuard.isCurrent(seq)) {
      return;
    }
    editDialog.error =
      isApiError(caught) && caught.code === ERROR_CODES.DUPLICATE_JERSEY
        ? '正式球员号码冲突，请修改号码'
        : describeError(caught, '保存失败，请稍后重试');
  } finally {
    if (editGuard.isCurrent(seq)) {
      editDialog.submitting = false;
    }
  }
}

// ---------------------------------------------------------------- lifecycle

async function confirmAction(message: string, confirmText: string): Promise<boolean> {
  try {
    await ElMessageBox.confirm(message, '二次确认', {
      type: 'warning',
      confirmButtonText: confirmText,
      cancelButtonText: '取消',
    });
    return true;
  } catch {
    return false;
  }
}

async function approve(row: PlayerAdmin): Promise<void> {
  if (!canApprove.value || !playerApprovable(row) || actionBusy.value !== null) {
    return;
  }
  const confirmed = await confirmAction(
    `确认通过「${row.name}」的审核？通过后账号可报名与签到，角色保持外挂。`,
    '通过审核',
  );
  if (!confirmed) {
    return;
  }
  actionBusy.value = `approve:${row.id}`;
  try {
    await api.post<PlayerAdmin>(`/players/${row.id}/approve`, undefined, {
      idempotencyKey: newIdempotencyKey(),
    });
    ElMessage.success('已通过审核');
    await reloadAfterStatusChange();
  } catch (caught) {
    ElMessage.error(describeError(caught, '审核失败，请稍后重试'));
  } finally {
    actionBusy.value = null;
  }
}

async function convert(row: PlayerAdmin): Promise<void> {
  if (!canEdit.value || !playerConvertible(row) || actionBusy.value !== null) {
    return;
  }
  const confirmed = await confirmAction(
    `确认将外挂「${row.name}」转为正式球员？将移除外挂角色并授予正式球员；号码被占用时需先修改号码。`,
    '确认转正',
  );
  if (!confirmed) {
    return;
  }
  actionBusy.value = `convert:${row.id}`;
  try {
    await api.post<PlayerAdmin>(
      `/players/${row.id}/convert`,
      {},
      {
        idempotencyKey: newIdempotencyKey(),
      },
    );
    ElMessage.success('已转为正式球员');
    await reloadAfterStatusChange();
  } catch (caught) {
    if (isApiError(caught) && caught.code === ERROR_CODES.DUPLICATE_JERSEY) {
      ElMessage.error('号码已被正式球员占用，请先在编辑中修改号码');
    } else {
      ElMessage.error(describeError(caught, '转正失败，请稍后重试'));
    }
  } finally {
    actionBusy.value = null;
  }
}

// ---------------------------------------------------------------- phone / wechat

function openPhone(row: PlayerAdmin): void {
  if (!canEdit.value || row.userId == null) {
    return;
  }
  phoneGuard.open();
  phoneDialog.player = row;
  phoneForm.phone = '';
  phoneDialog.error = '';
  phoneDialog.submitting = false;
  phoneDialog.visible = true;
}

async function submitPhone(): Promise<void> {
  if (phoneDialog.submitting) {
    return;
  }
  const player = phoneDialog.player;
  if (player?.userId == null) {
    return;
  }
  const phone = phoneForm.phone.trim();
  const invalid = phoneError(phone);
  if (invalid) {
    phoneDialog.error = invalid;
    return;
  }
  const seq = phoneGuard.current();
  phoneDialog.submitting = true;
  phoneDialog.error = '';
  try {
    await api.patch(`/users/${player.userId}/phone`, { phone });
    if (!phoneGuard.isCurrent(seq)) {
      void listFeed.reload();
      return;
    }
    phoneDialog.visible = false;
    ElMessage.success('手机号已换绑');
    await listFeed.reload();
  } catch (caught) {
    if (!phoneGuard.isCurrent(seq)) {
      return;
    }
    phoneDialog.error =
      isApiError(caught) && caught.code === ERROR_CODES.PHONE_EXISTS
        ? '手机号已注册'
        : describeError(caught, '换绑失败，请稍后重试');
  } finally {
    if (phoneGuard.isCurrent(seq)) {
      phoneDialog.submitting = false;
    }
  }
}

async function unbindWechat(row: PlayerAdmin): Promise<void> {
  if (!canEdit.value || !row.wechatBound || row.userId == null || actionBusy.value !== null) {
    return;
  }
  const confirmed = await confirmAction(
    `确认解绑「${row.name}」的微信？解绑后需重新授权才能绑定，登录态不受影响。`,
    '解绑微信',
  );
  if (!confirmed) {
    return;
  }
  actionBusy.value = `wechat:${row.id}`;
  try {
    await api.delete(`/users/${row.userId}/wechat-binding`);
    ElMessage.success('微信已解绑');
    await listFeed.reload();
  } catch (caught) {
    ElMessage.error(describeError(caught, '解绑失败，请稍后重试'));
  } finally {
    actionBusy.value = null;
  }
}

// ---------------------------------------------------------------- demote

function openDemote(row: PlayerAdmin): void {
  if (!canEdit.value || !playerDemotable(row)) {
    return;
  }
  if (row.roles.includes(ADMIN_ROLE_CODE)) {
    ElMessage.warning('该账号为管理员，请先在 B08 移除管理员角色');
    return;
  }
  demoteGuard.open();
  demoteDialog.player = row;
  demoteForm.reason = '';
  demoteDialog.error = '';
  demoteDialog.submitting = false;
  demoteDialog.visible = true;
}

async function submitDemote(): Promise<void> {
  if (demoteDialog.submitting) {
    return;
  }
  const player = demoteDialog.player;
  if (!player) {
    return;
  }
  const validationError = playerDemoteError(demoteForm.reason);
  if (validationError) {
    demoteDialog.error = validationError;
    return;
  }
  const seq = demoteGuard.current();
  const confirmed = await confirmAction(
    `确认将正式球员「${player.name}」转为外挂？${DEMOTE_NOTICE}`,
    '确认转为外挂',
  );
  if (!confirmed || !demoteGuard.isCurrent(seq)) {
    return;
  }
  demoteDialog.submitting = true;
  demoteDialog.error = '';
  try {
    await api.post<PlayerAdmin>(
      `/players/${player.id}/demote`,
      buildPlayerDemoteRequest(demoteForm.reason),
      { idempotencyKey: newIdempotencyKey() },
    );
    if (!demoteGuard.isCurrent(seq)) {
      void listFeed.reload();
      return;
    }
    demoteDialog.visible = false;
    ElMessage.success('已转为外挂');
    await reloadAfterStatusChange();
  } catch (caught) {
    if (!demoteGuard.isCurrent(seq)) {
      return;
    }
    demoteDialog.error = describeError(caught, '转为外挂失败，请稍后重试');
  } finally {
    if (demoteGuard.isCurrent(seq)) {
      demoteDialog.submitting = false;
    }
  }
}

// ---------------------------------------------------------------- disable

function openDisable(row: PlayerAdmin): void {
  if (!canEdit.value || !playerDisableable(row)) {
    return;
  }
  disableGuard.open();
  disableDialog.player = row;
  disableForm.reason = '';
  disableDialog.error = '';
  disableDialog.submitting = false;
  disableDialog.visible = true;
}

function onPlayerRowCommand(row: PlayerAdmin, command: number | string): void {
  switch (command) {
    case 'edit':
      openEdit(row);
      break;
    case 'phone':
      openPhone(row);
      break;
    case 'wechat':
      void unbindWechat(row);
      break;
    case 'approve':
      void approve(row);
      break;
    case 'convert':
      void convert(row);
      break;
    case 'demote':
      openDemote(row);
      break;
    case 'disable':
      openDisable(row);
      break;
    case 'restore':
      openRestore(row);
      break;
  }
}

async function submitDisable(): Promise<void> {
  if (disableDialog.submitting) {
    return;
  }
  const player = disableDialog.player;
  if (!player) {
    return;
  }
  const reason = disableForm.reason.trim();
  if (!reason) {
    disableDialog.error = '请输入注销原因';
    return;
  }
  if (reason.length > 200) {
    disableDialog.error = '注销原因不能超过 200 字';
    return;
  }
  const seq = disableGuard.current();
  const confirmed = await confirmAction(
    `确认注销「${player.name}」？注销后不可直接登录，将自动取消未开赛报名并递补；可通过「恢复」或重新入队复活。`,
    '确认注销',
  );
  if (!confirmed || !disableGuard.isCurrent(seq)) {
    return;
  }
  disableDialog.submitting = true;
  disableDialog.error = '';
  try {
    await api.post<PlayerAdmin>(
      `/players/${player.id}/disable`,
      { reason },
      { idempotencyKey: newIdempotencyKey() },
    );
    if (!disableGuard.isCurrent(seq)) {
      void listFeed.reload();
      return;
    }
    disableDialog.visible = false;
    ElMessage.success('球员已注销');
    await reloadAfterStatusChange();
  } catch (caught) {
    if (!disableGuard.isCurrent(seq)) {
      return;
    }
    disableDialog.error =
      isApiError(caught) && caught.code === ERROR_CODES.LAST_ADMIN_PROTECTED
        ? '不能注销最后一个管理员'
        : describeError(caught, '注销失败，请稍后重试');
  } finally {
    if (disableGuard.isCurrent(seq)) {
      disableDialog.submitting = false;
    }
  }
}

// ---------------------------------------------------------------- restore

function openRestore(row: PlayerAdmin): void {
  if (!canEdit.value || !playerRestorable(row)) {
    return;
  }
  restoreGuard.open();
  restoreDialog.player = row;
  restoreDialog.error = '';
  restoreDialog.submitting = false;
  Object.assign(restoreForm, {
    type: row.type,
    password: '',
    reason: '',
    name: row.name,
    jersey: row.jersey ?? null,
    region: row.region ?? '',
    remark: row.remark ?? '',
    position: row.position,
    secondaryPosition: row.secondaryPosition ?? null,
    thirdPosition: row.thirdPosition ?? null,
    skill: row.skill,
  });
  normalizeFormPositions(restoreForm);
  restoreDialog.visible = true;
}

async function submitRestore(): Promise<void> {
  if (restoreDialog.submitting) {
    return;
  }
  const player = restoreDialog.player;
  if (!player) {
    return;
  }
  const validationError = playerRestoreError(restoreForm);
  if (validationError) {
    restoreDialog.error = validationError;
    return;
  }
  const seq = restoreGuard.current();
  const confirmed = await confirmAction(
    `确认恢复「${player.name}」？恢复后账号为正常状态，旧角色清空并按目标类型重授，头像清空；历史数据保留，该账号需重新登录。`,
    '确认恢复',
  );
  if (!confirmed || !restoreGuard.isCurrent(seq)) {
    return;
  }
  restoreDialog.submitting = true;
  restoreDialog.error = '';
  try {
    await api.post<PlayerAdmin>(
      `/players/${player.id}/restore`,
      buildPlayerRestoreRequest(restoreForm),
      { idempotencyKey: newIdempotencyKey() },
    );
    if (!restoreGuard.isCurrent(seq)) {
      void listFeed.reload();
      return;
    }
    restoreDialog.visible = false;
    ElMessage.success('球员已恢复');
    await reloadAfterStatusChange();
  } catch (caught) {
    if (!restoreGuard.isCurrent(seq)) {
      return;
    }
    restoreDialog.error =
      isApiError(caught) && caught.code === ERROR_CODES.DUPLICATE_JERSEY
        ? '正式球员号码冲突，请修改号码'
        : describeError(caught, '恢复失败，请稍后重试');
  } finally {
    if (restoreGuard.isCurrent(seq)) {
      restoreDialog.submitting = false;
    }
  }
}

onMounted(() => {
  void listFeed.reload();
});
onUnmounted(() => {
  avatarUploadSeq += 1;
  revokeLocalPreview();
});
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h2>球员</h2>
        <p class="muted">新增、审核、外挂转正、转为外挂、注销与恢复；历史数据保留。头像为空时显示姓名首字。</p>
      </div>
      <el-button v-if="canEdit" type="primary" @click="openCreate">新增球员</el-button>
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

    <el-form class="player-filters filter-grid" :inline="true" @submit.prevent="search">
      <el-form-item label="姓名">
        <el-input
          v-model="filters.name"
          class="filter-input"
          maxlength="32"
          placeholder="搜索球员姓名"
          clearable
        />
      </el-form-item>
      <el-form-item label="地区">
        <el-input
          v-model="filters.region"
          class="filter-input"
          maxlength="64"
          placeholder="搜索地区"
          clearable
        />
      </el-form-item>
      <el-form-item label="类型">
        <el-select v-model="filters.type" class="filter-select" placeholder="全部" clearable>
          <el-option
            v-for="option in TYPE_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="管理员">
        <el-select v-model="filters.admin" class="filter-select" placeholder="全部" clearable>
          <el-option label="是" value="true" />
          <el-option label="否" value="false" />
        </el-select>
      </el-form-item>
      <el-form-item label="状态">
        <el-select v-model="filters.status" class="filter-select" placeholder="全部" clearable>
          <el-option
            v-for="option in STATUS_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="位置">
        <el-select v-model="filters.position" class="filter-select" placeholder="全部" clearable>
          <el-option
            v-for="code in POSITION_CODES"
            :key="code"
            :label="POSITION_TEXT[code]"
            :value="String(code)"
          />
        </el-select>
      </el-form-item>
      <el-form-item label="星级">
        <el-select v-model="filters.skillLevel" class="filter-select" placeholder="全部" clearable>
          <el-option
            v-for="level in SKILL_LEVELS"
            :key="level.code"
            :label="level.label"
            :value="String(level.code)"
          />
        </el-select>
      </el-form-item>
      <el-form-item class="filter-grid__full">
        <el-button type="primary" :loading="loading" @click="search">搜索</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </el-form-item>
    </el-form>

    <el-table
      ref="tableRef"
      class="players-table"
      v-loading="loading"
      :data="rows"
      empty-text="没有符合条件的球员"
      stripe
      @sort-change="onSortChange"
    >
      <el-table-column prop="jersey" label="号码" width="88" sortable="custom">
        <template #default="{ row }">{{ row.jersey ?? '—' }}</template>
      </el-table-column>
      <el-table-column label="头像" width="72" align="center">
        <template #default="{ row }">
          <img
            v-if="avatarSrc(row) && !failedAvatars.has(row.id)"
            class="player-avatar"
            :src="avatarSrc(row) ?? ''"
            alt=""
            loading="lazy"
            decoding="async"
            @error="markAvatarFailed(row.id)"
          />
          <span v-else class="player-avatar player-avatar--placeholder">
            {{ avatarPlaceholder(row.name) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="姓名" prop="name" width="160" />
      <el-table-column prop="region" label="地区" width="110" sortable="custom">
        <template #default="{ row }">{{ row.region || '—' }}</template>
      </el-table-column>
      <el-table-column label="备注" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ row.remark || '—' }}</template>
      </el-table-column>
      <el-table-column prop="type" label="类型" width="90" sortable="custom">
        <template #default="{ row }">
          <el-tag
            :type="playerTypeTone(row.type)"
            :class="{ 'player-type-tag--formal': row.type === PLAYER_TYPE.PLAYER }"
            effect="light"
          >
            {{ playerTypeText(row.type) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="admin" label="管理员" width="112" sortable="custom">
        <template #default="{ row }">{{ row.admin ? '是' : '' }}</template>
      </el-table-column>
      <el-table-column prop="status" label="状态" width="100" sortable="custom">
        <template #default="{ row }">
          <el-tag :type="playerStatusTone(row.status)" effect="light">
            {{ playerStatusText(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="position" label="位置" width="90" sortable="custom">
        <template #default="{ row }">{{ positionText(row.position) }}</template>
      </el-table-column>
      <el-table-column prop="skill" label="星级" width="92" sortable="custom">
        <template #default="{ row }">
          <SkillStars :skill="row.skill" :title="skillAriaLabel(row.skill)" />
        </template>
      </el-table-column>
      <el-table-column label="微信" width="92">
        <template #default="{ row }">{{ row.wechatBound ? '已绑定' : '未绑定' }}</template>
      </el-table-column>
      <el-table-column v-if="canEdit || canApprove" label="操作" width="88" fixed="right">
        <template #default="{ row }">
          <div class="row-actions">
            <el-dropdown
              v-if="canEdit || (canApprove && playerApprovable(row))"
              trigger="click"
              placement="bottom-end"
              @command="onPlayerRowCommand(row, $event)"
            >
              <el-button link type="primary" size="small" :disabled="actionBusy !== null">
                更多
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-if="canEdit" command="edit" :disabled="actionBusy !== null">
                    编辑
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="canEdit && row.userId != null"
                    command="phone"
                    :disabled="actionBusy !== null"
                  >
                    换绑
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="canEdit && row.wechatBound"
                    command="wechat"
                    :disabled="actionBusy !== null"
                  >
                    解绑微信
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="canApprove && playerApprovable(row)"
                    command="approve"
                    :disabled="actionBusy !== null"
                  >
                    通过
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="canEdit && playerConvertible(row)"
                    command="convert"
                    :disabled="actionBusy !== null"
                  >
                    转正
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="canEdit && playerDemotable(row)"
                    command="demote"
                    :disabled="actionBusy !== null"
                  >
                    转为外挂
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="canEdit && playerDisableable(row)"
                    command="disable"
                    class="row-action--danger"
                    :disabled="actionBusy !== null"
                  >
                    注销
                  </el-dropdown-item>
                  <el-dropdown-item
                    v-if="canEdit && playerRestorable(row)"
                    command="restore"
                    :disabled="actionBusy !== null"
                  >
                    恢复
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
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
      v-model="createDialog.visible"
      title="新增球员"
      width="620px"
      :show-close="!createDialog.submitting"
      :close-on-click-modal="!createDialog.submitting"
      :close-on-press-escape="!createDialog.submitting"
    >
      <p class="muted small">
        创建后账号即为正常状态、免审核；初始密码请线下告知球员，头像可在创建后通过编辑上传。
      </p>
      <el-form label-width="88px">
        <el-form-item label="手机号">
          <el-input v-model="createForm.phone" maxlength="11" placeholder="11 位手机号" />
        </el-form-item>
        <el-form-item label="初始密码">
          <el-input
            v-model="createForm.password"
            type="password"
            show-password
            maxlength="64"
            autocomplete="new-password"
            placeholder="8–64 位，含字母和数字"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-radio-group v-model="createForm.type">
            <el-radio-button
              v-for="option in CREATE_TYPE_OPTIONS"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }}
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="姓名">
          <el-input v-model="createForm.name" maxlength="32" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="号码">
          <el-input-number
            v-model="createForm.jersey"
            :min="0"
            :max="65535"
            :precision="0"
            controls-position="right"
          />
          <span class="muted small">选填；正式球员号码不可重复</span>
        </el-form-item>
        <el-form-item label="地区">
          <el-input v-model="createForm.region" maxlength="64" placeholder="如：上海" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input
            v-model="createForm.remark"
            type="textarea"
            :rows="2"
            maxlength="200"
            show-word-limit
            placeholder="选填，最多 200 字"
          />
        </el-form-item>
        <el-form-item label="第一位置">
          <el-select v-model="createForm.position" @change="normalizeFormPositions(createForm)">
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="第二位置">
          <el-select v-model="createForm.secondaryPosition" @change="normalizeFormPositions(createForm)">
            <el-option label="无" :value="null" />
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
              :disabled="code === createForm.position || code === createForm.thirdPosition"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="第三位置">
          <el-select
            v-model="createForm.thirdPosition"
            :disabled="createForm.secondaryPosition === null"
          >
            <el-option label="无" :value="null" />
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
              :disabled="code === createForm.position || code === createForm.secondaryPosition"
            />
          </el-select>
          <span class="muted small">第三位置需先选择第二位置，三者不可重复</span>
        </el-form-item>
        <el-form-item label="星级">
          <el-input-number
            v-model="createForm.skill"
            :min="1"
            :max="5"
            :precision="2"
            :step="0.01"
            :value-on-clear="3"
            controls-position="right"
          />
          <span class="muted small skill-hint">1.00–5.00，最多两位小数。</span>
        </el-form-item>
      </el-form>
      <p v-if="createDialog.error" class="dialog-error">{{ createDialog.error }}</p>
      <template #footer>
        <el-button :disabled="createDialog.submitting" @click="createDialog.visible = false">
          取消
        </el-button>
        <el-button type="primary" :loading="createDialog.submitting" @click="submitCreate">
          创建球员
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="editDialog.visible"
      title="编辑球员"
      width="620px"
      :show-close="!editDialog.submitting"
      :close-on-click-modal="!editDialog.submitting"
      :close-on-press-escape="!editDialog.submitting"
      @closed="resetAvatarState(null)"
    >
      <div v-if="editDialog.player?.userId != null" class="avatar-editor">
        <button
          type="button"
          class="avatar-picker"
          :disabled="avatarUploading || editDialog.submitting"
          aria-label="选择头像"
          @click="pickAvatar"
        >
          <img
            v-if="avatarPreview && !previewBroken"
            :src="avatarPreview"
            alt="头像预览"
            @error="previewBroken = true"
          />
          <span v-else class="player-avatar player-avatar--large">
            {{ avatarPlaceholder(editForm.name || editDialog.player?.name) }}
          </span>
        </button>
        <input
          ref="avatarInput"
          type="file"
          accept="image/jpeg,image/png,image/webp"
          class="visually-hidden"
          @change="onAvatarChange"
        />
        <div class="avatar-editor__meta">
          <el-button
            size="small"
            :disabled="avatarUploading || editDialog.submitting"
            @click="pickAvatar"
          >
            选择头像
          </el-button>
          <p class="muted small">JPG/PNG/WebP，不超过 5MB，自动压缩</p>
          <p v-if="avatarUploading" class="muted small">头像上传中…</p>
          <p v-if="avatarFileError" class="dialog-error">{{ avatarFileError }}</p>
          <p v-if="avatarUploadError" class="dialog-error">{{ avatarUploadError }}</p>
        </div>
      </div>
      <p v-else class="muted small">无账号球员不可上传头像。</p>

      <el-form label-width="88px">
        <el-form-item label="姓名">
          <el-input v-model="editForm.name" maxlength="32" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="号码">
          <el-input-number
            v-model="editForm.jersey"
            :min="0"
            :max="65535"
            :precision="0"
            controls-position="right"
          />
          <span class="muted small">无号码球员可留空；已有号码不可清空</span>
        </el-form-item>
        <el-form-item label="地区">
          <el-input v-model="editForm.region" maxlength="64" placeholder="如：上海" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input
            v-model="editForm.remark"
            type="textarea"
            :rows="2"
            maxlength="200"
            show-word-limit
            placeholder="选填，最多 200 字"
          />
        </el-form-item>
        <el-form-item label="第一位置">
          <el-select v-model="editForm.position" @change="onPositionChange">
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="第二位置">
          <el-select v-model="editForm.secondaryPosition" @change="onPositionChange">
            <el-option label="无" :value="null" />
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
              :disabled="code === editForm.position || code === editForm.thirdPosition"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="第三位置">
          <el-select
            v-model="editForm.thirdPosition"
            :disabled="editForm.secondaryPosition === null"
          >
            <el-option label="无" :value="null" />
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
              :disabled="code === editForm.position || code === editForm.secondaryPosition"
            />
          </el-select>
          <span class="muted small">第三位置需先选择第二位置，三者不可重复</span>
        </el-form-item>
        <el-form-item label="星级">
          <el-input-number
            v-model="editForm.skill"
            :min="1"
            :max="5"
            :precision="2"
            :step="0.01"
            :value-on-clear="3"
            controls-position="right"
          />
          <span class="muted small skill-hint">1.00–5.00，最多两位小数。</span>
          <span class="muted small skill-hint">
            显示规则：小数部分 0.00–0.49 记为整星，0.50–0.99 记为半星；当前为
            {{ skillLevelText(editForm.skill) }}。
          </span>
        </el-form-item>
      </el-form>
      <p v-if="editDialog.error" class="dialog-error">{{ editDialog.error }}</p>
      <template #footer>
        <el-button :disabled="editDialog.submitting" @click="editDialog.visible = false">
          取消
        </el-button>
        <el-button
          type="primary"
          :loading="editDialog.submitting"
          :disabled="avatarUploading"
          @click="submitEdit"
        >
          保存修改
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="phoneDialog.visible"
      title="换绑手机号"
      width="440px"
      :show-close="!phoneDialog.submitting"
      :close-on-click-modal="!phoneDialog.submitting"
      :close-on-press-escape="!phoneDialog.submitting"
    >
      <p class="muted small">
        当前账号：{{ phoneDialog.player?.name }}（{{ phoneDialog.player?.phoneMasked ?? '—' }}）
      </p>
      <el-form label-width="88px">
        <el-form-item label="新手机号">
          <el-input v-model="phoneForm.phone" maxlength="11" placeholder="请输入新手机号" />
        </el-form-item>
      </el-form>
      <p v-if="phoneDialog.error" class="dialog-error">{{ phoneDialog.error }}</p>
      <template #footer>
        <el-button :disabled="phoneDialog.submitting" @click="phoneDialog.visible = false">
          取消
        </el-button>
        <el-button type="primary" :loading="phoneDialog.submitting" @click="submitPhone">
          确认换绑
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="disableDialog.visible"
      title="注销球员"
      width="480px"
      :show-close="!disableDialog.submitting"
      :close-on-click-modal="!disableDialog.submitting"
      :close-on-press-escape="!disableDialog.submitting"
    >
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="注销后不可直接登录；未开赛报名将自动取消并递补，最后一名管理员不可注销，可通过「恢复」复活。"
      />
      <el-form label-width="88px">
        <el-form-item label="注销原因">
          <el-input
            v-model="disableForm.reason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="注销原因（将记入审计）"
          />
        </el-form-item>
      </el-form>
      <p v-if="disableDialog.error" class="dialog-error">{{ disableDialog.error }}</p>
      <template #footer>
        <el-button :disabled="disableDialog.submitting" @click="disableDialog.visible = false">
          取消
        </el-button>
        <el-button type="danger" :loading="disableDialog.submitting" @click="submitDisable">
          确认注销
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="demoteDialog.visible"
      title="转为外挂"
      width="520px"
      :show-close="!demoteDialog.submitting"
      :close-on-click-modal="!demoteDialog.submitting"
      :close-on-press-escape="!demoteDialog.submitting"
    >
      <p class="muted small">
        球员：{{ demoteDialog.player?.name }}（当前类型：正式球员）
      </p>
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="`转为外挂后${DEMOTE_NOTICE}持管理员角色需先在角色权限中移除管理员角色。`"
      />
      <el-form label-width="108px">
        <el-form-item label="转为外挂原因">
          <el-input
            v-model="demoteForm.reason"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-word-limit
            placeholder="转为外挂原因（必填，将记入审计）"
          />
        </el-form-item>
      </el-form>
      <p v-if="demoteDialog.error" class="dialog-error">{{ demoteDialog.error }}</p>
      <template #footer>
        <el-button :disabled="demoteDialog.submitting" @click="demoteDialog.visible = false">
          取消
        </el-button>
        <el-button type="warning" :loading="demoteDialog.submitting" @click="submitDemote">
          确认转为外挂
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="restoreDialog.visible"
      title="恢复球员"
      width="620px"
      :show-close="!restoreDialog.submitting"
      :close-on-click-modal="!restoreDialog.submitting"
      :close-on-press-escape="!restoreDialog.submitting"
    >
      <p class="muted small">
        恢复后账号为正常状态；旧角色清空并按目标类型重授；档案按本次提交更新，头像清空，历史数据保留；不发通知。
      </p>
      <el-form label-width="88px">
        <el-form-item label="手机号">
          <el-input :model-value="restoreDialog.player?.phoneMasked ?? '—'" readonly />
        </el-form-item>
        <el-form-item label="类型">
          <el-radio-group v-model="restoreForm.type">
            <el-radio-button
              v-for="option in CREATE_TYPE_OPTIONS"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }}
            </el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="初始密码">
          <el-input
            v-model="restoreForm.password"
            type="password"
            show-password
            maxlength="64"
            autocomplete="new-password"
            placeholder="留空沿用旧密码；填写须 8–64 位含字母和数字"
          />
        </el-form-item>
        <el-form-item label="姓名">
          <el-input v-model="restoreForm.name" maxlength="32" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="号码">
          <el-input-number
            v-model="restoreForm.jersey"
            :min="0"
            :max="65535"
            :precision="0"
            controls-position="right"
          />
          <span class="muted small">选填；正式球员号码不可重复</span>
        </el-form-item>
        <el-form-item label="地区">
          <el-input v-model="restoreForm.region" maxlength="64" placeholder="如：上海" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input
            v-model="restoreForm.remark"
            type="textarea"
            :rows="2"
            maxlength="200"
            show-word-limit
            placeholder="选填，最多 200 字"
          />
        </el-form-item>
        <el-form-item label="第一位置">
          <el-select
            v-model="restoreForm.position"
            @change="normalizeFormPositions(restoreForm)"
          >
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="第二位置">
          <el-select
            v-model="restoreForm.secondaryPosition"
            @change="normalizeFormPositions(restoreForm)"
          >
            <el-option label="无" :value="null" />
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
              :disabled="code === restoreForm.position || code === restoreForm.thirdPosition"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="第三位置">
          <el-select
            v-model="restoreForm.thirdPosition"
            :disabled="restoreForm.secondaryPosition === null"
          >
            <el-option label="无" :value="null" />
            <el-option
              v-for="code in POSITION_CODES"
              :key="code"
              :label="POSITION_TEXT[code]"
              :value="code"
              :disabled="
                code === restoreForm.position || code === restoreForm.secondaryPosition
              "
            />
          </el-select>
          <span class="muted small">第三位置需先选择第二位置，三者不可重复</span>
        </el-form-item>
        <el-form-item label="星级">
          <el-input-number
            v-model="restoreForm.skill"
            :min="1"
            :max="5"
            :precision="2"
            :step="0.01"
            :value-on-clear="3"
            controls-position="right"
          />
          <span class="muted small skill-hint">1.00–5.00，最多两位小数。</span>
        </el-form-item>
        <el-form-item label="恢复原因">
          <el-input
            v-model="restoreForm.reason"
            type="textarea"
            :rows="2"
            maxlength="200"
            show-word-limit
            placeholder="恢复原因（必填，将记入审计）"
          />
        </el-form-item>
      </el-form>
      <p v-if="restoreDialog.error" class="dialog-error">{{ restoreDialog.error }}</p>
      <template #footer>
        <el-button :disabled="restoreDialog.submitting" @click="restoreDialog.visible = false">
          取消
        </el-button>
        <el-button type="primary" :loading="restoreDialog.submitting" @click="submitRestore">
          确认恢复
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.players-table :deep(.el-table__header .cell) {
  white-space: nowrap;
}

.skill-hint {
  width: 100%;
  margin-top: 4px;
}
.page-head {
  margin-bottom: 16px;
}

.player-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  margin-bottom: 8px;
}

.filter-input {
  width: 168px;
}

.filter-select {
  width: 128px;
}

.player-avatar {
  display: inline-grid;
  place-items: center;
  width: 34px;
  height: 34px;
  object-fit: cover;
  color: #fff;
  font-size: 14px;
  font-weight: 700;
  background: var(--yh-navy);
  border-radius: 50%;
}

.player-avatar--large {
  width: 72px;
  height: 72px;
  font-size: 26px;
}

.avatar-editor {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 16px;
}

.avatar-picker {
  flex: none;
  width: 72px;
  height: 72px;
  padding: 0;
  overflow: hidden;
  background: none;
  border: 0;
  border-radius: 50%;
  cursor: pointer;
}

.avatar-picker img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  border-radius: 50%;
}

.avatar-editor__meta p {
  margin: 4px 0 0;
}

.visually-hidden {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
}
</style>
