<script setup lang="ts">
import { ERROR_CODES, describeError, isApiError, isVersionConflict } from '@yunhefc/api-client';
import { VOTE_CREATE_ANY, VOTE_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type { VoteAdminSummary, VoteBallotRow } from '@yunhefc/shared';
import {
  VOTE_OPTION_MAX_COUNT,
  VOTE_OPTION_MIN_COUNT,
  formatDateTime,
  validateVoteImage,
  voteStatusLabel,
  voteStatusTone,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';

import { fromPickerDate, shanghaiDayAt, toPickerDate } from '../features/time/picker';
import {
  cancelVote,
  createVote,
  deleteVote,
  listBallots,
  listVotes,
  updateVoteDeadline,
  updateVoteText,
  uploadVoteImage,
} from '../features/vote/api';
import {
  VOTE_STATUS_OPTIONS,
  emptyVoteForm,
  buildVoteCreatePayload,
  buildVoteTextUpdatePayload,
  newVoteOption,
  voteFieldErrors,
  voteFormErrors,
  voteRowOpen,
} from '../features/vote/form';
import type { VoteFormState, VoteOptionForm } from '../features/vote/form';
import { useSessionStore } from '../stores/session';

type VoteDialogMode = 'create' | 'edit';

const session = useSessionStore();
const canCreate = computed(() => hasPermission(session.permissions, VOTE_CREATE_ANY));
const canManage = computed(() => hasPermission(session.permissions, VOTE_MANAGE_ANY));

const rows = ref<VoteAdminSummary[]>([]);
const total = ref(0);
const page = ref(1);
const pageSize = ref(10);
const statusFilter = ref('');
const loading = ref(false);
const error = ref('');
let requestSeq = 0;

const voteDialog = reactive({
  visible: false,
  mode: 'create' as VoteDialogMode,
  submitting: false,
  error: '',
  /** 编辑对象行（VOT-05 行，含 options 与 version，P-177 取数源）。 */
  vote: null as VoteAdminSummary | null,
});
const voteForm = reactive<VoteFormState>(emptyVoteForm());
const fieldErrors = reactive<Record<string, string>>({});
/** 每选项一行上传状态；index 对齐 voteForm.options。 */
const uploadingOption = ref<number | null>(null);
const localPreviewUrls = new Set<string>();
const activeFileInput = ref<HTMLInputElement | null>(null);
let fileTargetIndex = -1;

const deadlineDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  vote: null as VoteAdminSummary | null,
  /** picker 本地墙钟。 */
  deadlineAt: null as Date | null,
});

const ballotsDrawer = reactive({
  visible: false,
  vote: null as VoteAdminSummary | null,
  rows: [] as VoteBallotRow[],
  total: 0,
  page: 1,
  pageSize: 10,
  loading: false,
  error: '',
});
let ballotsSeq = 0;

const actionBusy = ref<string | null>(null);

const voteDialogTitle = computed(() => (voteDialog.mode === 'create' ? '创建投票' : '改文字'));

const canAddOption = computed(() => voteForm.options.length < VOTE_OPTION_MAX_COUNT);
const canRemoveOption = computed(() => voteForm.options.length > VOTE_OPTION_MIN_COUNT);

/** el-select 清空后可能回写 undefined/null，统一视为未选择。 */
function isBlank(value: unknown): boolean {
  return value === '' || value === null || value === undefined;
}

function clearFieldErrors(): void {
  for (const key of Object.keys(fieldErrors)) {
    delete fieldErrors[key];
  }
}

/** 与创建/改文字表单绑定的字段；其余（如 imageObjectKey）回落对话框级，保证 40001 始终可见。 */
const KNOWN_FORM_FIELDS = new Set(['title', 'description', 'deadlineAt', 'maxChoices', 'options']);

function applyFieldErrors(errors: Record<string, string>, message = ''): void {
  clearFieldErrors();
  const extras: string[] = [];
  for (const [field, text] of Object.entries(errors)) {
    if (KNOWN_FORM_FIELDS.has(field)) {
      fieldErrors[field] = text;
    } else {
      extras.push(text);
    }
  }
  if (extras.length > 0) {
    voteDialog.error = message ? `${message}：${extras.join('；')}` : extras.join('；');
  }
}

/** 表单里的墙钟 Date 转真实时刻后再校验/提交。 */
function toRealForm(form: VoteFormState): VoteFormState {
  return { ...form, deadlineAt: form.deadlineAt ? fromPickerDate(form.deadlineAt) : null };
}

function displayableImageUrl(url: string | null | undefined): string {
  return typeof url === 'string' && /^https?:\/\//i.test(url) ? url : '';
}

function revokeLocalPreviews(): void {
  for (const url of localPreviewUrls) {
    URL.revokeObjectURL(url);
  }
  localPreviewUrls.clear();
}

// ---------------------------------------------------------------- list

async function load(): Promise<void> {
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  try {
    const result = await listVotes({
      page: page.value,
      pageSize: pageSize.value,
      ...(isBlank(statusFilter.value) ? {} : { status: Number(statusFilter.value) }),
    });
    if (seq !== requestSeq) {
      return;
    }
    rows.value = result.items;
    total.value = result.total;
  } catch (caught) {
    if (seq !== requestSeq) {
      return;
    }
    error.value = describeError(caught, '加载失败，请稍后重试');
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

function onFilterChange(): void {
  page.value = 1;
  void load();
}

function resetFilters(): void {
  statusFilter.value = '';
  page.value = 1;
  void load();
}

function onPageChange(): void {
  void load();
}

function onSizeChange(): void {
  page.value = 1;
  void load();
}

// ---------------------------------------------------------------- dialogs

function resetOptionRows(options: VoteOptionForm[]): void {
  voteForm.options = options;
}

function openCreate(): void {
  if (!canCreate.value) {
    return;
  }
  const defaults = emptyVoteForm();
  voteForm.title = defaults.title;
  voteForm.description = defaults.description;
  voteForm.maxChoices = defaults.maxChoices;
  voteForm.deadlineAt = toPickerDate(shanghaiDayAt(3, 20).toISOString());
  resetOptionRows(defaults.options);
  voteDialog.mode = 'create';
  voteDialog.vote = null;
  voteDialog.error = '';
  clearFieldErrors();
  voteDialog.visible = true;
}

/** 改文字（VOT-07）：选项明细取自 VOT-05 行（P-177）；截止与图不在本对话框修改。 */
function openEdit(row: VoteAdminSummary): void {
  if (!canCreate.value || actionBusy.value !== null || !voteRowOpen(row)) {
    return;
  }
  // 编辑（VOT-07）只回填可改字段：截止与 maxChoices 不在本对话框修改，保持默认。
  voteForm.title = row.title;
  voteForm.description = row.description;
  resetOptionRows(
    row.options.map((option) => ({
      id: option.id,
      label: option.label,
      imageObjectKey: null,
      previewUrl: displayableImageUrl(option.imageUrl),
    })),
  );
  voteDialog.mode = 'edit';
  voteDialog.vote = row;
  voteDialog.error = '';
  clearFieldErrors();
  voteDialog.visible = true;
}

function closeVoteDialog(): void {
  voteDialog.visible = false;
  revokeLocalPreviews();
  uploadingOption.value = null;
}

function openDeadline(row: VoteAdminSummary): void {
  if (!canManage.value || !voteRowOpen(row)) {
    return;
  }
  deadlineDialog.vote = row;
  deadlineDialog.deadlineAt = toPickerDate(row.deadlineAt);
  deadlineDialog.error = '';
  deadlineDialog.visible = true;
}

// ---------------------------------------------------------------- option images (VOT-12)

function pickOptionImage(index: number): void {
  if (voteDialog.mode !== 'create' || uploadingOption.value !== null) {
    return;
  }
  fileTargetIndex = index;
  activeFileInput.value?.click();
}

async function onOptionFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  const index = fileTargetIndex;
  const option = voteForm.options[index];
  if (!file || !option) {
    return;
  }
  const invalid = validateVoteImage(file);
  if (invalid) {
    await ElMessageBox.alert(invalid, '无法上传图片', {
      type: 'warning',
      confirmButtonText: '知道了',
    }).catch(() => undefined);
    return;
  }
  const blobUrl = URL.createObjectURL(file);
  localPreviewUrls.add(blobUrl);
  revokeOptionPreview(option);
  option.previewUrl = blobUrl;
  option.imageObjectKey = null;
  uploadingOption.value = index;
  try {
    const uploaded = await uploadVoteImage(file);
    option.imageObjectKey = uploaded.objectKey;
    if (displayableImageUrl(uploaded.signedUrl)) {
      URL.revokeObjectURL(blobUrl);
      localPreviewUrls.delete(blobUrl);
      option.previewUrl = uploaded.signedUrl;
    }
  } catch (caught) {
    option.previewUrl = null;
    await ElMessageBox.alert(describeError(caught, '上传失败，请稍后重试'), '无法上传图片', {
      type: 'warning',
      confirmButtonText: '知道了',
    }).catch(() => undefined);
  } finally {
    if (uploadingOption.value === index) {
      uploadingOption.value = null;
    }
  }
}

function revokeOptionPreview(option: VoteOptionForm): void {
  if (option.previewUrl?.startsWith('blob:')) {
    URL.revokeObjectURL(option.previewUrl);
    localPreviewUrls.delete(option.previewUrl);
  }
}

function removeOptionImage(index: number): void {
  const option = voteForm.options[index];
  if (!option || uploadingOption.value !== null) {
    return;
  }
  revokeOptionPreview(option);
  option.previewUrl = null;
  option.imageObjectKey = null;
}

// ---------------------------------------------------------------- options rows

function addOption(): void {
  if (voteDialog.mode !== 'create' || !canAddOption.value) {
    return;
  }
  voteForm.options.push(newVoteOption());
}

function removeOption(index: number): void {
  if (voteDialog.mode !== 'create' || !canRemoveOption.value || uploadingOption.value !== null) {
    return;
  }
  const [removed] = voteForm.options.splice(index, 1);
  if (removed) {
    revokeOptionPreview(removed);
  }
  if (voteForm.maxChoices > voteForm.options.length) {
    voteForm.maxChoices = voteForm.options.length;
  }
}

// ---------------------------------------------------------------- write error handling

/** 写操作统一错误口径：40901 刷新重填、40921 终态刷新、40001 字段级（按来源对话框落位）。 */
async function reportWriteError(
  caught: unknown,
  dialog: 'vote' | 'deadline' | null = null,
): Promise<void> {
  if (isVersionConflict(caught)) {
    voteDialog.visible = false;
    deadlineDialog.visible = false;
    ElMessage.error('已被他人修改，请刷新后重新填写');
    await load();
    return;
  }
  if (isApiError(caught) && caught.code === ERROR_CODES.VOTE_ALREADY_CLOSED) {
    voteDialog.visible = false;
    deadlineDialog.visible = false;
    ElMessage.error(describeError(caught, '投票已结束或已取消'));
    await load();
    return;
  }
  const errors = voteFieldErrors(caught);
  const message = describeError(caught, '操作失败，请稍后重试');
  if (Object.keys(errors).length === 0) {
    ElMessage.error(message);
    return;
  }
  if (dialog === 'deadline') {
    deadlineDialog.error = `${message}：${Object.values(errors).join('；')}`;
    return;
  }
  applyFieldErrors(errors, message);
}

// ---------------------------------------------------------------- submit

async function submitVote(): Promise<void> {
  if (voteDialog.submitting || uploadingOption.value !== null) {
    if (uploadingOption.value !== null) {
      ElMessage.warning('图片上传中，请稍候');
    }
    return;
  }
  const real = toRealForm(voteForm);
  const errors = voteFormErrors(real, new Date(), voteDialog.mode);
  if (Object.keys(errors).length > 0) {
    voteDialog.error = '';
    applyFieldErrors(errors as Record<string, string>);
    return;
  }
  clearFieldErrors();
  voteDialog.error = '';
  voteDialog.submitting = true;
  try {
    if (voteDialog.mode === 'create') {
      await createVote(buildVoteCreatePayload(real));
      voteDialog.visible = false;
      revokeLocalPreviews();
      page.value = 1;
      ElMessage.success('投票已创建，已通知全体可见成员');
      await load();
      return;
    }
    const target = voteDialog.vote;
    if (!target) {
      return;
    }
    await updateVoteText(target.id, buildVoteTextUpdatePayload(real, target.version));
    voteDialog.visible = false;
    revokeLocalPreviews();
    ElMessage.success('文字已更新');
    await load();
  } catch (caught) {
    await reportWriteError(caught, 'vote');
  } finally {
    voteDialog.submitting = false;
  }
}

async function submitDeadline(): Promise<void> {
  if (deadlineDialog.submitting) {
    return;
  }
  const target = deadlineDialog.vote;
  if (!target) {
    return;
  }
  const real = deadlineDialog.deadlineAt ? fromPickerDate(deadlineDialog.deadlineAt) : null;
  if (!real) {
    deadlineDialog.error = '请选择截止时间';
    return;
  }
  if (real.getTime() <= Date.now()) {
    deadlineDialog.error = '截止时间必须晚于当前时间';
    return;
  }
  deadlineDialog.submitting = true;
  deadlineDialog.error = '';
  try {
    await updateVoteDeadline(target.id, {
      deadlineAt: real.toISOString(),
      version: target.version,
    });
    deadlineDialog.visible = false;
    ElMessage.success('截止时间已更新');
    await load();
  } catch (caught) {
    await reportWriteError(caught, 'deadline');
  } finally {
    deadlineDialog.submitting = false;
  }
}

async function cancelVoteRow(row: VoteAdminSummary): Promise<void> {
  if (!canManage.value || !voteRowOpen(row) || actionBusy.value !== null) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      `取消「${row.title}」后投票立即进入终态、只读留痕且不可重开，将向全体可见成员发送取消通知（通知 16）。确认取消？`,
      '取消投票',
      { type: 'warning', confirmButtonText: '确认取消', cancelButtonText: '返回' },
    );
  } catch {
    return;
  }
  actionBusy.value = `cancel:${row.id}`;
  try {
    await cancelVote(row.id, { version: row.version });
    ElMessage.success('投票已取消，已发送取消通知');
    await load();
  } catch (caught) {
    await reportWriteError(caught);
  } finally {
    actionBusy.value = null;
  }
}

async function deleteVoteRow(row: VoteAdminSummary): Promise<void> {
  if (!canManage.value || actionBusy.value !== null) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      `删除「${row.title}」为伪删除：投票、选项与选票记录一并隐藏，选项图尽力清理。确认删除？`,
      '删除投票',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '返回' },
    );
  } catch {
    return;
  }
  actionBusy.value = `delete:${row.id}`;
  try {
    await deleteVote(row.id, { version: row.version });
    ElMessage.success('投票已删除');
    if (rows.value.length === 1 && page.value > 1) {
      page.value -= 1;
    }
    await load();
  } catch (caught) {
    await reportWriteError(caught);
  } finally {
    actionBusy.value = null;
  }
}

// ---------------------------------------------------------------- ballots drawer

function openBallots(row: VoteAdminSummary): void {
  ballotsDrawer.vote = row;
  ballotsDrawer.rows = [];
  ballotsDrawer.total = 0;
  ballotsDrawer.page = 1;
  ballotsDrawer.error = '';
  ballotsDrawer.visible = true;
  void loadBallots();
}

async function loadBallots(): Promise<void> {
  const vote = ballotsDrawer.vote;
  if (!vote) {
    return;
  }
  const seq = ++ballotsSeq;
  ballotsDrawer.loading = true;
  ballotsDrawer.error = '';
  try {
    const result = await listBallots(vote.id, ballotsDrawer.page, ballotsDrawer.pageSize);
    if (seq !== ballotsSeq) {
      return;
    }
    ballotsDrawer.rows = result.items;
    ballotsDrawer.total = result.total;
  } catch (caught) {
    if (seq !== ballotsSeq) {
      return;
    }
    ballotsDrawer.error = describeError(caught, '实名明细加载失败，请稍后重试');
  } finally {
    if (seq === ballotsSeq) {
      ballotsDrawer.loading = false;
    }
  }
}

function onBallotsPageChange(): void {
  void loadBallots();
}

function onBallotsSizeChange(): void {
  ballotsDrawer.page = 1;
  void loadBallots();
}

onMounted(load);
onBeforeUnmount(() => {
  revokeLocalPreviews();
});
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h2>投票管理</h2>
        <p class="muted">
          发起队内投票并在进行中管理；截止即自动终态、不可重开，取消后只读留痕。文字修正仅限进行中，选项发布后不可增删、图不可换。
        </p>
      </div>
      <el-button v-if="canCreate" type="primary" @click="openCreate">新建投票</el-button>
    </div>

    <el-alert
      v-if="error"
      class="page-error"
      type="error"
      :title="error"
      :closable="false"
      show-icon
    >
      <el-button size="small" @click="load">重试</el-button>
    </el-alert>

    <div class="toolbar">
      <el-select
        v-model="statusFilter"
        class="status-filter"
        placeholder="全部状态"
        clearable
        @change="onFilterChange"
      >
        <el-option
          v-for="option in VOTE_STATUS_OPTIONS"
          :key="option.value"
          :label="option.text"
          :value="option.value"
        />
      </el-select>
      <el-button :disabled="!isBlank(statusFilter)" @click="resetFilters">清空条件</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" empty-text="暂无投票" stripe>
      <el-table-column label="标题" prop="title" min-width="200" show-overflow-tooltip />
      <el-table-column label="状态" width="130">
        <template #default="{ row }">
          <el-tag
            :type="voteStatusTone(row.status)"
            effect="light"
            :title="row.status === 0 && row.closed ? '已过截止时间，等待自动终态' : undefined"
          >
            {{ voteStatusLabel(row.status, row.closed) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="选项数" width="80">
        <template #default="{ row }">{{ row.optionCount }}</template>
      </el-table-column>
      <el-table-column label="已投/应投" width="110">
        <template #default="{ row }">{{ row.votedCount }} / {{ row.eligibleCount }}</template>
      </el-table-column>
      <el-table-column label="截止时间" min-width="160">
        <template #default="{ row }">{{ formatDateTime(row.deadlineAt) }}</template>
      </el-table-column>
      <el-table-column label="创建人" prop="createdByName" width="110" />
      <el-table-column label="操作" width="280" fixed="right">
        <template #default="{ row }">
          <div class="row-actions">
            <template v-if="voteRowOpen(row)">
              <el-button
                v-if="canCreate"
                link
                type="primary"
                size="small"
                :disabled="actionBusy !== null"
                @click="openEdit(row)"
              >
                改文字
              </el-button>
              <el-button
                v-if="canManage"
                link
                type="primary"
                size="small"
                :disabled="actionBusy !== null"
                @click="openDeadline(row)"
              >
                改截止
              </el-button>
              <el-button
                v-if="canManage"
                link
                type="danger"
                size="small"
                :disabled="actionBusy !== null"
                @click="cancelVoteRow(row)"
              >
                取消
              </el-button>
            </template>
            <el-button v-if="canManage" link type="primary" size="small" @click="openBallots(row)">
              明细
            </el-button>
            <el-button
              v-if="canManage"
              link
              type="danger"
              size="small"
              :disabled="actionBusy !== null"
              @click="deleteVoteRow(row)"
            >
              删除
            </el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div class="table-footer">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>

    <el-dialog
      v-model="voteDialog.visible"
      :title="voteDialogTitle"
      width="680px"
      @closed="closeVoteDialog"
    >
      <el-form label-width="96px">
        <el-form-item label="标题" :error="fieldErrors.title">
          <el-input
            v-model="voteForm.title"
            maxlength="64"
            show-word-limit
            placeholder="例如 春季队服选型"
          />
        </el-form-item>
        <el-form-item label="描述" :error="fieldErrors.description">
          <el-input
            v-model="voteForm.description"
            type="textarea"
            :rows="3"
            maxlength="500"
            show-word-limit
            placeholder="可选，说明投票目的"
          />
        </el-form-item>
        <el-form-item
          v-if="voteDialog.mode === 'create'"
          label="截止时间"
          :error="fieldErrors.deadlineAt"
        >
          <el-date-picker
            v-model="voteForm.deadlineAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="晚于当前时间"
            class="full"
          />
        </el-form-item>
        <el-form-item
          v-if="voteDialog.mode === 'create'"
          label="最多可选"
          :error="fieldErrors.maxChoices"
        >
          <el-input-number
            v-model="voteForm.maxChoices"
            :min="1"
            :max="VOTE_OPTION_MAX_COUNT"
            controls-position="right"
          />
          <span class="muted small">1–选项数；1 为单选。统一单多选，不另设模式。</span>
        </el-form-item>
        <el-form-item label="选项" :error="fieldErrors.options">
          <div class="option-list">
            <div v-for="(option, index) in voteForm.options" :key="index" class="option-row">
              <span class="option-index">{{ index + 1 }}</span>
              <el-input
                v-model="option.label"
                maxlength="64"
                class="option-label"
                :placeholder="`选项 ${index + 1}（必填）`"
              />
              <div class="option-image">
                <template v-if="option.previewUrl">
                  <el-image :src="option.previewUrl" fit="cover" class="option-thumb" />
                  <el-button
                    v-if="voteDialog.mode === 'create'"
                    link
                    type="danger"
                    size="small"
                    :disabled="uploadingOption !== null"
                    @click="removeOptionImage(index)"
                  >
                    移除
                  </el-button>
                </template>
                <el-button
                  v-else-if="voteDialog.mode === 'create'"
                  link
                  type="primary"
                  size="small"
                  :loading="uploadingOption === index"
                  :disabled="uploadingOption !== null && uploadingOption !== index"
                  @click="pickOptionImage(index)"
                >
                  传图
                </el-button>
                <span v-else class="muted small">无图</span>
              </div>
              <el-button
                v-if="voteDialog.mode === 'create'"
                link
                type="danger"
                size="small"
                :disabled="!canRemoveOption || uploadingOption !== null"
                @click="removeOption(index)"
              >
                删除行
              </el-button>
            </div>
            <div v-if="voteDialog.mode === 'create'" class="option-actions">
              <el-button
                size="small"
                :disabled="!canAddOption || uploadingOption !== null"
                @click="addOption"
              >
                添加选项
              </el-button>
              <span class="muted small">
                选项 {{ VOTE_OPTION_MIN_COUNT }}–{{ VOTE_OPTION_MAX_COUNT }} 个；每选项至多 1
                图（JPG/PNG/WebP，≤5MB）
              </span>
            </div>
            <p v-else class="muted small">发布后选项不可增删、图不可换/补/删；此处仅修改文字。</p>
          </div>
        </el-form-item>
      </el-form>
      <p v-if="voteDialog.error" class="dialog-error">{{ voteDialog.error }}</p>
      <template #footer>
        <el-button @click="voteDialog.visible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="voteDialog.submitting"
          :disabled="uploadingOption !== null"
          @click="submitVote"
        >
          {{ voteDialog.mode === 'create' ? '创建并发布' : '保存文字' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="deadlineDialog.visible" title="改截止时间" width="460px">
      <el-form label-width="96px">
        <el-form-item label="新截止时间">
          <el-date-picker
            v-model="deadlineDialog.deadlineAt"
            type="datetime"
            format="YYYY-MM-DD HH:mm"
            placeholder="晚于当前时间"
            class="full"
          />
        </el-form-item>
      </el-form>
      <p class="muted small">可提前或推后；到点自动进入「已结束」终态，不可重开。</p>
      <p v-if="deadlineDialog.error" class="dialog-error">{{ deadlineDialog.error }}</p>
      <template #footer>
        <el-button @click="deadlineDialog.visible = false">返回</el-button>
        <el-button type="primary" :loading="deadlineDialog.submitting" @click="submitDeadline">
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="ballotsDrawer.visible" title="实名明细" size="620px">
      <div v-if="ballotsDrawer.vote" class="ballots-head muted small">
        {{ ballotsDrawer.vote.title }} · 已投 {{ ballotsDrawer.vote.votedCount }} / 应投
        {{ ballotsDrawer.vote.eligibleCount }}
      </div>
      <el-alert
        v-if="ballotsDrawer.error"
        class="page-error"
        type="error"
        :title="ballotsDrawer.error"
        :closable="false"
        show-icon
      >
        <el-button size="small" @click="loadBallots">重试</el-button>
      </el-alert>
      <el-table
        v-loading="ballotsDrawer.loading"
        :data="ballotsDrawer.rows"
        empty-text="暂无投票记录"
        stripe
      >
        <el-table-column label="投票人" min-width="120">
          <template #default="{ row }">
            {{ row.userName
            }}<span v-if="row.jersey !== null && row.jersey !== undefined"
              >（{{ row.jersey }}号）</span
            >
          </template>
        </el-table-column>
        <el-table-column label="所选选项" min-width="180">
          <template #default="{ row }">{{ row.choiceLabels.join('、') || '—' }}</template>
        </el-table-column>
        <el-table-column label="最近投票时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.lastVotedAt) }}</template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <el-pagination
          v-model:current-page="ballotsDrawer.page"
          v-model:page-size="ballotsDrawer.pageSize"
          background
          layout="total, sizes, prev, pager, next"
          :total="ballotsDrawer.total"
          :page-sizes="[10, 20, 50]"
          @current-change="onBallotsPageChange"
          @size-change="onBallotsSizeChange"
        />
      </div>
    </el-drawer>

    <input
      ref="activeFileInput"
      type="file"
      accept="image/jpeg,image/png,image/webp"
      hidden
      @change="onOptionFileChange"
    />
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

.status-filter {
  width: 140px;
}

.option-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.option-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.option-index {
  width: 20px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  text-align: right;
}

.option-label {
  flex: 1;
}

.option-image {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 96px;
}

.option-thumb {
  width: 40px;
  height: 40px;
  border-radius: 4px;
  background: #f5f7fa;
}

.ballots-head {
  margin-bottom: 12px;
}

.row-actions .el-button + .el-button {
  margin-left: 8px;
}
</style>
