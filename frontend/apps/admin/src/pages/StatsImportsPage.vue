<script setup lang="ts">
import { describeError } from '@yunhefc/api-client';
import { STATS_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type { StatsImportAdminSummary } from '@yunhefc/shared';
import {
  STATS_IMPORT_KEYWORD_MAX,
  STATS_IMPORT_LEGACY_ID_MAX,
  STATS_IMPORT_SOURCE_MAX,
  creatorDisplayText,
  formatDateTime,
  playerLabel,
  statsImportPlayerText,
  statsImportSeasonText,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onMounted, reactive, ref } from 'vue';

import {
  createStatsImport,
  deleteStatsImport,
  listStatsImports,
  listStatsImportPlayers,
  updateStatsImport,
} from '../features/stats-import/api';
import {
  emptyStatsImportForm,
  statsImportChangedPayload,
  statsImportFieldErrors,
  statsImportFormErrors,
  statsImportFormOf,
  statsImportPayload,
  type StatsImportFormErrorField,
} from '../features/stats-import/form';
import { useSessionStore } from '../stores/session';

interface PlayerOption {
  id: number;
  label: string;
}

const session = useSessionStore();
const canManage = computed(() => hasPermission(session.permissions, STATS_MANAGE_ANY));

const filters = reactive({ season: '', source: '', keyword: '' });
const rows = ref<StatsImportAdminSummary[]>([]);
const total = ref(0);
const page = ref(1);
const pageSize = ref(10);
const loading = ref(false);
const error = ref('');
let requestSeq = 0;

const playerOptions = ref<PlayerOption[]>([]);
const playersLoading = ref(false);
const playersError = ref('');

const dialog = reactive({
  visible: false,
  mode: 'create' as 'create' | 'edit',
  id: 0,
  submitting: false,
});
const editingRow = ref<StatsImportAdminSummary | null>(null);
const form = reactive(emptyStatsImportForm());
const fieldErrors = reactive<Partial<Record<StatsImportFormErrorField, string>>>({});

const dialogTitle = computed(() => (dialog.mode === 'create' ? '新增历史排行榜数据' : '编辑历史排行榜数据'));

function clearErrors(): void {
  Object.keys(fieldErrors).forEach((key) => delete fieldErrors[key as StatsImportFormErrorField]);
}

async function loadPlayers(): Promise<void> {
  if (playerOptions.value.length > 0 || playersLoading.value) {
    return;
  }
  playersLoading.value = true;
  playersError.value = '';
  try {
    const players = await listStatsImportPlayers();
    playerOptions.value = players.map((player) => ({
      id: player.id,
      label: playerLabel({ name: player.name, jersey: player.jersey, position: player.position }),
    }));
  } catch (caught) {
    playersError.value = describeError(caught, '球员候选加载失败，请稍后重试');
  } finally {
    playersLoading.value = false;
  }
}

function ensurePlayerOption(playerId: number, label: string): void {
  if (!playerOptions.value.some((option) => option.id === playerId)) {
    playerOptions.value = [...playerOptions.value, { id: playerId, label }];
  }
}

async function load(): Promise<void> {
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  try {
    const result = await listStatsImports({
      season: filters.season,
      source: filters.source,
      keyword: filters.keyword,
      page: page.value,
      pageSize: pageSize.value,
    });
    if (seq === requestSeq) {
      rows.value = result.items;
      total.value = result.total;
    }
  } catch (caught) {
    if (seq === requestSeq) {
      error.value = describeError(caught, '加载失败，请稍后重试');
    }
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

function reload(): void {
  page.value = 1;
  void load();
}

async function openCreate(): Promise<void> {
  await loadPlayers();
  dialog.mode = 'create';
  dialog.id = 0;
  editingRow.value = null;
  Object.assign(form, emptyStatsImportForm());
  clearErrors();
  dialog.visible = true;
}

async function openEdit(row: StatsImportAdminSummary): Promise<void> {
  await loadPlayers();
  ensurePlayerOption(row.playerId, statsImportPlayerText(row));
  dialog.mode = 'edit';
  dialog.id = row.id;
  editingRow.value = row;
  Object.assign(form, statsImportFormOf(row));
  clearErrors();
  dialog.visible = true;
}

async function submitDialog(): Promise<void> {
  clearErrors();
  const errors = statsImportFormErrors(form);
  if (Object.keys(errors).length > 0) {
    Object.assign(fieldErrors, errors);
    return;
  }
  if (dialog.submitting) {
    return;
  }
  dialog.submitting = true;
  try {
    if (dialog.mode === 'create') {
      const payload = statsImportPayload(form);
      if (!payload) {
        return;
      }
      await createStatsImport(payload);
    } else {
      if (!editingRow.value) {
        return;
      }
      const changed = statsImportChangedPayload(form, editingRow.value);
      if (!changed) {
        return;
      }
      if (Object.keys(changed).length === 0) {
        dialog.visible = false;
        ElMessage.info('没有需要保存的修改');
        return;
      }
      await updateStatsImport(dialog.id, changed);
    }
  } catch (caught) {
    const serverErrors = statsImportFieldErrors(caught);
    if (Object.keys(serverErrors).length > 0) {
      Object.assign(fieldErrors, serverErrors);
    }
    ElMessage.error(describeError(caught, '保存失败，请稍后重试'));
    return;
  } finally {
    dialog.submitting = false;
  }
  dialog.visible = false;
  ElMessage.success(dialog.mode === 'create' ? '数据已新增' : '数据已更新');
  await load();
}

async function remove(row: StatsImportAdminSummary): Promise<void> {
  const label = `${statsImportPlayerText(row)} · ${statsImportSeasonText(row.season)} · ${row.source}`;
  try {
    await ElMessageBox.confirm(
      `删除后「${label}」将不再叠加到排行榜，且无法恢复展示。`,
      '删除历史排行榜数据',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    );
  } catch {
    return;
  }
  try {
    await deleteStatsImport(row.id);
  } catch (caught) {
    ElMessage.error(describeError(caught, '删除失败，请稍后重试'));
    await load();
    return;
  }
  ElMessage.success('数据已删除');
  if (rows.value.length === 1 && page.value > 1) {
    page.value -= 1;
  }
  await load();
}

onMounted(load);
</script>

<template>
  <section class="stats-imports-page">
    <div class="page-head">
      <div>
        <h2>历史排行榜</h2>
        <p class="muted">
          维护旧系统导入的排行榜基线；仅在排行榜读取时叠加，不影响球队页、看板与其他统计入口。
        </p>
      </div>
      <div class="page-actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
        <el-button v-if="canManage" type="primary" @click="openCreate">新增数据</el-button>
      </div>
    </div>

    <el-alert v-if="error" class="page-error" type="error" :title="error" :closable="false" show-icon>
      <el-button size="small" @click="load">重试</el-button>
    </el-alert>

    <template v-else>
      <p v-if="!canManage" class="muted readonly-hint">只读：没有管理历史排行榜数据的权限。</p>

      <div class="filters filter-stack">
        <el-input
          v-model="filters.season"
          class="filter-input"
          placeholder="赛季（2026 或 HIST）"
          clearable
          @keyup.enter="reload"
        />
        <el-input
          v-model="filters.source"
          class="filter-input filter-source"
          placeholder="来源（如 legacy_leaderboard_2024_2026）"
          clearable
          @keyup.enter="reload"
        />
        <el-input
          v-model="filters.keyword"
          class="filter-input"
          :maxlength="STATS_IMPORT_KEYWORD_MAX"
          placeholder="球员姓名或旧系统球员 ID"
          clearable
          @keyup.enter="reload"
        />
        <el-button type="primary" plain @click="reload">搜索</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无历史排行榜数据">
        <el-table-column label="球员" min-width="160">
          <template #default="{ row }">
            <span>{{ statsImportPlayerText(row) }}</span>
            <span class="muted player-id">ID {{ row.playerId }}</span>
          </template>
        </el-table-column>
        <el-table-column label="赛季" min-width="190">
          <template #default="{ row }">{{ statsImportSeasonText(row.season) }}</template>
        </el-table-column>
        <el-table-column prop="source" label="来源" min-width="220" />
        <el-table-column prop="legacyPlayerId" label="旧系统球员 ID" min-width="140" />
        <el-table-column prop="appearances" label="出场" width="84" align="right" />
        <el-table-column prop="goals" label="进球" width="84" align="right" />
        <el-table-column prop="assists" label="助攻" width="84" align="right" />
        <el-table-column label="导入时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.importedAt) }}</template>
        </el-table-column>
        <el-table-column label="创建人" width="120">
          <template #default="{ row }">
            {{ creatorDisplayText({ name: row.createdByName, userId: row.createdBy }) }}
          </template>
        </el-table-column>
        <el-table-column label="更新时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column v-if="canManage" label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @current-change="load"
          @size-change="reload"
        />
      </div>
    </template>

    <el-dialog v-model="dialog.visible" :title="dialogTitle" width="620px">
      <el-form label-position="top" @submit.prevent>
        <el-form-item label="球员" :error="fieldErrors.playerId">
          <el-select
            v-model="form.playerId"
            filterable
            :loading="playersLoading"
            placeholder="选择球员"
            class="full-width"
          >
            <el-option
              v-for="option in playerOptions"
              :key="option.id"
              :label="option.label"
              :value="option.id"
            />
          </el-select>
          <p v-if="playersError" class="field-hint field-hint--error">
            {{ playersError }}
            <el-button link type="primary" @click="loadPlayers">重试</el-button>
          </p>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="赛季" :error="fieldErrors.season">
            <el-input v-model="form.season" maxlength="4" placeholder="2026 或 HIST" />
          </el-form-item>
          <el-form-item label="来源" :error="fieldErrors.source">
            <el-input
              v-model="form.source"
              :maxlength="STATS_IMPORT_SOURCE_MAX"
              placeholder="legacy_leaderboard_2024_2026"
            />
          </el-form-item>
        </div>
        <el-form-item label="旧系统球员 ID" :error="fieldErrors.legacyPlayerId">
          <el-input
            v-model="form.legacyPlayerId"
            :maxlength="STATS_IMPORT_LEGACY_ID_MAX"
            placeholder="多个旧系统球员 ID 用逗号分隔"
          />
        </el-form-item>
        <div class="form-grid form-grid--three">
          <el-form-item label="出场次数" :error="fieldErrors.appearances">
            <el-input v-model="form.appearances" type="number" min="0" step="1" />
          </el-form-item>
          <el-form-item label="进球" :error="fieldErrors.goals">
            <el-input v-model="form.goals" type="number" min="0" step="1" />
          </el-form-item>
          <el-form-item label="助攻" :error="fieldErrors.assists">
            <el-input v-model="form.assists" type="number" min="0" step="1" />
          </el-form-item>
        </div>
        <p class="field-hint">
          同一球员在同一赛季与来源下仅可保留一条导入数据；伪删除后重新新增同键会复用原记录。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="dialog.submitting" @click="submitDialog">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.stats-imports-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.page-head h2 {
  margin: 0 0 4px;
}

.page-actions {
  display: flex;
  gap: 8px;
}

.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.filter-input {
  width: 200px;
}

.filter-source {
  width: 280px;
}

.player-id {
  margin-left: 6px;
  font-size: 12px;
}

.full-width {
  width: 100%;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.form-grid--three {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.field-hint {
  margin: 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.field-hint--error {
  color: var(--el-color-danger);
}

.readonly-hint {
  margin: 0;
}

@media (max-width: 760px) {
  .form-grid,
  .form-grid--three {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
