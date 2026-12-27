<script setup lang="ts">
import { ERROR_CODES, describeError, resolveWriteConflict } from '@yunhefc/api-client';
import { FIXEDGROUP_MANAGE_ANY, hasPermission } from '@yunhefc/permissions';
import type {
  FixedGroupCycleDetail,
  FixedGroupCycleSummary,
  FixedGroupMember,
  FixedGroupPairing,
} from '@yunhefc/shared';
import {
  creatorDisplayText,
  fixedGroupLabels,
  fixedGroupMemberLabel,
  fixedGroupMembersMissingPositions,
  fixedGroupName,
  fixedGroupRateText,
  fixedGroupStatusText,
  fixedGroupStatusTone,
  formatDateTime,
  positionText,
} from '@yunhefc/shared';
import { usePagedFeed } from '@yunhefc/shared/use-paged-feed';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, onMounted, reactive, ref } from 'vue';

import SkillStars from '../components/SkillStars.vue';
import {
  adjustCycle,
  generateCycle,
  getCycle,
  listCycles,
  listPairings,
  publishCycle,
  swapMembers,
} from '../features/fixedgroup/api';
import { FIXED_GROUP_FIELD_HELP } from '../features/fixedgroup/field-help';
import {
  FIXED_GROUP_STATUS_OPTIONS,
  adjustmentError,
  buildAdjustRequest,
  cycleFilterKey,
  draftDirty,
  draftOf,
  movedDraft,
  pairingCounts,
  quarterFilterError,
  swapError,
} from '../features/fixedgroup/rules';
import type { FixedGroupDraft } from '../features/fixedgroup/rules';
import { useSessionStore } from '../stores/session';

const session = useSessionStore();
const canManage = computed(() => hasPermission(session.permissions, FIXEDGROUP_MANAGE_ANY));

const statusFilter = ref('');
const quarterFilter = ref('');
const quarterFilterMessage = ref('');

const listFeed = usePagedFeed<FixedGroupCycleSummary>({
  fetchPage: ({ key, page, pageSize }) => {
    const [status, quarter] = key.split('|');
    return listCycles({
      page,
      pageSize,
      ...(status ? { status: Number(status) } : {}),
      ...(quarter ? { quarter } : {}),
    });
  },
  pageSizes: [10, 20, 50, 100],
  errorText: '周期列表加载失败，请稍后重试',
});
const { items: cycles, total, page, pageSize, loading, error } = listFeed;

const actionBusy = ref<string | null>(null);
const detailDrawer = reactive({
  visible: false,
  loading: false,
  error: '',
  id: 0,
  detail: null as FixedGroupCycleDetail | null,
});
const draft = ref<FixedGroupDraft | null>(null);
const selectedPlayerId = ref<number | null>(null);
const dragPlayerId = ref<number | null>(null);
const pairings = ref<FixedGroupPairing[]>([]);
const pairingsDialog = reactive({ visible: false });
const metaHelpVisible = ref(false);
const swapDialog = reactive({
  visible: false,
  submitting: false,
  error: '',
  outGroupNo: null as number | null,
  outPlayerId: null as number | null,
  inGroupNo: null as number | null,
  inPlayerId: null as number | null,
});

const detail = computed(() => detailDrawer.detail);
const drawerTitle = computed(() =>
  detail.value
    ? `${detail.value.quarter} · ${fixedGroupStatusText(detail.value.status)}`
    : '固定小组周期',
);
const isDraft = computed(() => detail.value?.status === 0);
const isPublished = computed(() => detail.value?.status === 1);
const dirty = computed(() =>
  detail.value && draft.value ? draftDirty(draft.value, detail.value) : false,
);

const displayGroups = computed<{ groupNo: number; players: FixedGroupMember[] }[]>(() => {
  if (draft.value) {
    return draft.value.groups.map((group) => ({
      groupNo: group.groupNo,
      players: group.players,
    }));
  }
  return (detail.value?.groups ?? []).map((group) => ({
    groupNo: group.groupNo,
    players: group.members,
  }));
});
const displayPool = computed<FixedGroupMember[]>(() =>
  draft.value ? draft.value.pool : (detail.value?.pool ?? []),
);

const snapshotRows = computed(() => {
  const rows: (FixedGroupMember & { groupLabel: string })[] = [];
  for (const group of displayGroups.value) {
    for (const player of group.players) {
      rows.push({ ...player, groupLabel: fixedGroupName(group.groupNo) });
    }
  }
  for (const player of displayPool.value) {
    rows.push({ ...player, groupLabel: '机动池' });
  }
  return rows.sort((a, b) => a.rankNo - b.rankNo || a.playerId - b.playerId);
});

const pairingCountRows = computed(() => pairingCounts(pairings.value));

const swapGroups = computed(() => detail.value?.groups ?? []);
const swapOutPlayers = computed(
  () => swapGroups.value.find((group) => group.groupNo === swapDialog.outGroupNo)?.members ?? [],
);
const swapInPlayers = computed(
  () => swapGroups.value.find((group) => group.groupNo === swapDialog.inGroupNo)?.members ?? [],
);

function memberRole(member: FixedGroupMember): string {
  const parts = [
    positionText(member.position),
    member.secondaryPosition === null ? '' : positionText(member.secondaryPosition),
    member.thirdPosition === null ? '' : positionText(member.thirdPosition),
  ].filter((part) => part && part !== '—');
  return parts.length ? parts.join('/') : '位置未填';
}

// ---------------------------------------------------------------- list

function applyFilters(): void {
  const message = quarterFilterError(quarterFilter.value);
  quarterFilterMessage.value = message ?? '';
  if (message) {
    return;
  }
  void listFeed.refreshKey(cycleFilterKey(statusFilter.value, quarterFilter.value));
}

function resetFilters(): void {
  statusFilter.value = '';
  quarterFilter.value = '';
  quarterFilterMessage.value = '';
  void listFeed.refreshKey('');
}

function onPageChange(next: number): void {
  void listFeed.setPage(next);
}

function onSizeChange(next: number): void {
  void listFeed.setPageSize(next);
}

onMounted(() => {
  void listFeed.reload();
});

// ---------------------------------------------------------------- detail

function applyDetail(updated: FixedGroupCycleDetail): void {
  detailDrawer.detail = updated;
  detailDrawer.id = updated.id;
  draft.value = updated.status === 0 ? draftOf(updated) : null;
  selectedPlayerId.value = null;
  dragPlayerId.value = null;
}

async function loadDetail(id: number): Promise<void> {
  detailDrawer.loading = true;
  detailDrawer.error = '';
  try {
    const loaded = await getCycle(id);
    applyDetail(loaded);
    try {
      pairings.value = (await listPairings(id)).items;
    } catch {
      pairings.value = [];
    }
  } catch (caught) {
    detailDrawer.error = describeError(caught, '周期详情加载失败，请稍后重试');
  } finally {
    detailDrawer.loading = false;
  }
}

function openDetail(row: FixedGroupCycleSummary): void {
  detailDrawer.visible = true;
  detailDrawer.id = row.id;
  detailDrawer.detail = null;
  detailDrawer.error = '';
  draft.value = null;
  pairings.value = [];
  void loadDetail(row.id);
}

async function refreshAfterConflict(): Promise<void> {
  if (detailDrawer.id) {
    await loadDetail(detailDrawer.id);
  }
  await listFeed.reload();
}

/** 40923/40924/40925 按 05 展示：刷新后再提示，避免继续基于旧状态操作。 */
async function handleWriteError(caught: unknown, fallback: string): Promise<void> {
  const conflict = await resolveWriteConflict(caught, 'fixedgroup', refreshAfterConflict);
  if (!conflict) {
    ElMessage.error(describeError(caught, fallback));
    return;
  }
  const message = describeError(caught, fallback);
  if (conflict.code === ERROR_CODES.FIXED_GROUP_ROSTER_INVALID) {
    ElMessage.warning(`${message}（已刷新为最新名单，请重新调整）`);
  } else {
    ElMessage.warning(`${message}（已刷新）`);
  }
}

// ---------------------------------------------------------------- write actions

async function generateNext(): Promise<void> {
  if (!canManage.value || actionBusy.value !== null) {
    return;
  }
  const confirmed = await ElMessageBox.confirm(
    '将生成下一自然季度草稿；若该季度已有草稿会被覆盖。是否继续？',
    '生成固定小组草稿',
    { type: 'warning', confirmButtonText: '生成', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false);
  if (!confirmed) {
    return;
  }
  actionBusy.value = 'generate';
  try {
    const created = await generateCycle({ confirm: true });
    detailDrawer.visible = true;
    applyDetail(created);
    pairings.value = [];
    ElMessage.success('已生成草稿');
    await listFeed.reload();
  } catch (caught) {
    await handleWriteError(caught, '生成失败，请稍后重试');
  } finally {
    actionBusy.value = null;
  }
}

async function regenerate(): Promise<void> {
  const current = detail.value;
  if (!canManage.value || !current || actionBusy.value !== null) {
    return;
  }
  const confirmed = await ElMessageBox.confirm(
    `将按当前在册名单重新统计并覆盖「${current.quarter}」草稿，随机种子与名单可能变化。是否继续？`,
    '重新生成草稿',
    { type: 'warning', confirmButtonText: '重新生成', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false);
  if (!confirmed) {
    return;
  }
  actionBusy.value = 'regenerate';
  try {
    const updated = await generateCycle({ quarter: current.quarter, confirm: true });
    applyDetail(updated);
    ElMessage.success('已重新生成草稿');
    await listFeed.reload();
  } catch (caught) {
    await handleWriteError(caught, '重新生成失败，请稍后重试');
  } finally {
    actionBusy.value = null;
  }
}

function discardDraft(): void {
  if (!detail.value) {
    return;
  }
  draft.value = detail.value.status === 0 ? draftOf(detail.value) : null;
  selectedPlayerId.value = null;
}

async function saveDraft(): Promise<void> {
  const current = detail.value;
  if (!canManage.value || !current || !draft.value || actionBusy.value !== null) {
    return;
  }
  const invalid = adjustmentError(draft.value, current);
  if (invalid) {
    ElMessage.warning(invalid);
    return;
  }
  actionBusy.value = 'save';
  try {
    const updated = await adjustCycle(current.id, buildAdjustRequest(draft.value, current));
    applyDetail(updated);
    ElMessage.success('草稿已保存');
  } catch (caught) {
    await handleWriteError(caught, '保存失败，请稍后重试');
  } finally {
    actionBusy.value = null;
  }
}

async function publish(): Promise<void> {
  const current = detail.value;
  if (!canManage.value || !current || current.status !== 0 || actionBusy.value !== null) {
    return;
  }
  if (dirty.value) {
    ElMessage.warning('有未保存的草稿调整，请先保存后再公示');
    return;
  }
  const missing = fixedGroupMembersMissingPositions(current);
  if (missing.length > 0) {
    await ElMessageBox.alert(
      `以下固定组成员三级位置未齐，无法公示：${missing.map(fixedGroupMemberLabel).join('、')}`,
      '无法公示',
      { type: 'warning', confirmButtonText: '知道了' },
    ).catch(() => undefined);
    return;
  }
  const confirmed = await ElMessageBox.confirm(
    `公示「${current.quarter}」后名单锁定，仅允许固定组梯队内跨组等额互换，并通知全体正式球员与管理员。是否继续？`,
    '公示固定小组',
    { type: 'warning', confirmButtonText: '公示', cancelButtonText: '取消' },
  )
    .then(() => true)
    .catch(() => false);
  if (!confirmed) {
    return;
  }
  actionBusy.value = 'publish';
  try {
    const updated = await publishCycle(current.id);
    applyDetail(updated);
    ElMessage.success('已公示，已通知正式球员与管理员');
    await listFeed.reload();
  } catch (caught) {
    await handleWriteError(caught, '公示失败，请稍后重试');
  } finally {
    actionBusy.value = null;
  }
}

// ---------------------------------------------------------------- draft editing

function movePlayer(playerId: number, targetGroupNo: number | null): void {
  if (!isDraft.value || !draft.value) {
    return;
  }
  draft.value = movedDraft(draft.value, playerId, targetGroupNo);
  selectedPlayerId.value = null;
}

function onPlayerClick(playerId: number): void {
  if (!isDraft.value) {
    return;
  }
  selectedPlayerId.value = selectedPlayerId.value === playerId ? null : playerId;
}

function onGroupClick(groupNo: number): void {
  if (selectedPlayerId.value === null) {
    return;
  }
  movePlayer(selectedPlayerId.value, groupNo);
}

function onPoolClick(): void {
  if (selectedPlayerId.value === null) {
    return;
  }
  movePlayer(selectedPlayerId.value, null);
}

function onDragStart(playerId: number, event: DragEvent): void {
  if (!isDraft.value) {
    return;
  }
  dragPlayerId.value = playerId;
  event.dataTransfer?.setData('text/plain', String(playerId));
}

function onDrop(targetGroupNo: number | null, event: DragEvent): void {
  event.preventDefault();
  if (!isDraft.value) {
    return;
  }
  const raw = dragPlayerId.value ?? Number(event.dataTransfer?.getData('text/plain'));
  dragPlayerId.value = null;
  if (Number.isInteger(raw) && raw > 0) {
    movePlayer(raw, targetGroupNo);
  }
}

// ---------------------------------------------------------------- swap

function openSwap(): void {
  if (!isPublished.value || !canManage.value || swapGroups.value.length < 2) {
    return;
  }
  const out = swapGroups.value[0];
  const target = swapGroups.value[1];
  swapDialog.outGroupNo = out?.groupNo ?? null;
  swapDialog.outPlayerId = null;
  swapDialog.inGroupNo = target?.groupNo ?? null;
  swapDialog.inPlayerId = null;
  swapDialog.error = '';
  swapDialog.visible = true;
}

function onOutGroupChange(): void {
  swapDialog.outPlayerId = null;
}

function onInGroupChange(): void {
  swapDialog.inPlayerId = null;
}

async function submitSwap(): Promise<void> {
  const current = detail.value;
  if (!current || swapDialog.submitting) {
    return;
  }
  if (
    swapDialog.outGroupNo === null ||
    swapDialog.outPlayerId === null ||
    swapDialog.inGroupNo === null ||
    swapDialog.inPlayerId === null
  ) {
    swapDialog.error = '请选择换出与换入的固定组及球员';
    return;
  }
  const request = {
    outGroupNo: swapDialog.outGroupNo,
    outPlayerId: swapDialog.outPlayerId,
    inGroupNo: swapDialog.inGroupNo,
    inPlayerId: swapDialog.inPlayerId,
  };
  const invalid = swapError(current, request);
  if (invalid) {
    swapDialog.error = invalid;
    return;
  }
  swapDialog.submitting = true;
  swapDialog.error = '';
  try {
    const updated = await swapMembers(current.id, request);
    applyDetail(updated);
    swapDialog.visible = false;
    ElMessage.success('已互换并留痕');
  } catch (caught) {
    await handleWriteError(caught, '互换失败，请稍后重试');
  } finally {
    swapDialog.submitting = false;
  }
}
</script>

<template>
  <section>
    <div class="page-head">
      <div>
        <h2>固定小组</h2>
        <p class="muted">
          按自然季度统计出场数、出勤率、星级、胜率与进攻数据生成固定组；草稿可调整，公示后仅允许固定组梯队内跨组等额互换。
        </p>
      </div>
      <el-button
        v-if="canManage"
        type="primary"
        :loading="actionBusy === 'generate'"
        @click="generateNext"
      >
        生成下一季度草稿
      </el-button>
    </div>

    <div class="toolbar">
      <el-select v-model="statusFilter" placeholder="全部状态" style="width: 150px" clearable>
        <el-option label="全部状态" value="" />
        <el-option
          v-for="option in FIXED_GROUP_STATUS_OPTIONS"
          :key="option.value"
          :label="option.text"
          :value="option.value"
        />
      </el-select>
      <el-input
        v-model="quarterFilter"
        placeholder="季度筛选，如 2027Q1"
        clearable
        style="width: 190px"
        @keyup.enter="applyFilters"
      />
      <el-button @click="applyFilters">查询</el-button>
      <el-button link @click="resetFilters">重置</el-button>
      <span v-if="quarterFilterMessage" class="page-error-inline">{{ quarterFilterMessage }}</span>
    </div>

    <el-table v-loading="loading" :data="cycles" empty-text="暂无周期" stripe>
      <el-table-column prop="quarter" label="季度" width="110" />
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag :type="fixedGroupStatusTone(row.status)" effect="light">
            {{ fixedGroupStatusText(row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="统计窗口" min-width="210">
        <template #default="{ row }">
          {{ row.statsWindow.start }} ~ {{ row.statsWindow.end }}
        </template>
      </el-table-column>
      <el-table-column label="创建人" min-width="120">
        <template #default="{ row }">
          {{
            creatorDisplayText({
              name: row.generatedByName,
              userId: row.generatedBy,
              system: row.generatedBy == null,
            })
          }}
        </template>
      </el-table-column>
      <el-table-column label="生成时间" min-width="160">
        <template #default="{ row }">{{ formatDateTime(row.generatedAt) }}</template>
      </el-table-column>
      <el-table-column label="公示时间" min-width="160">
        <template #default="{ row }">{{ formatDateTime(row.publishedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">
            {{ row.status === 0 ? '编辑草稿' : '查看' }}
          </el-button>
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

    <div v-if="error" class="page-error">
      {{ error }}
      <el-button link type="primary" @click="listFeed.reload()">重试</el-button>
    </div>

    <el-drawer v-model="detailDrawer.visible" :title="drawerTitle" size="980px">
      <div v-loading="detailDrawer.loading" class="fg-detail">
        <el-alert
          v-if="detailDrawer.error"
          type="error"
          :closable="false"
          class="page-error"
          :title="detailDrawer.error"
        >
          <el-button link type="primary" @click="loadDetail(detailDrawer.id)">重试</el-button>
        </el-alert>

        <template v-if="detail">
          <div class="fg-meta">
            <div class="fg-meta__item">
              <span class="muted small">统计窗口</span>
              <span>{{ detail.statsWindow.start }} ~ {{ detail.statsWindow.end }}</span>
            </div>
            <div class="fg-meta__item">
              <span class="muted small">生成时间</span>
              <span>{{ formatDateTime(detail.generatedAt) }}</span>
            </div>
            <div class="fg-meta__item">
              <span class="muted small">公示时间</span>
              <span>{{ formatDateTime(detail.publishedAt) }}</span>
            </div>
            <div class="fg-meta__item">
              <span class="muted small">随机种子</span>
              <span class="fg-mono">{{ detail.seed }}</span>
            </div>
            <div class="fg-meta__item fg-meta__item--wide">
              <span class="muted small">名单指纹</span>
              <span class="fg-mono" :title="detail.rosterFingerprint">
                {{ detail.rosterFingerprint }}
              </span>
            </div>
            <div class="fg-meta__item">
              <el-button link type="primary" @click="metaHelpVisible = true">详细说明</el-button>
            </div>
          </div>

          <el-alert
            v-if="detail.warnings.length"
            type="warning"
            :closable="false"
            title="生成提醒"
            class="fg-warnings"
          >
            <ul class="fg-warning-list">
              <li v-for="(warning, index) in detail.warnings" :key="index">{{ warning }}</li>
            </ul>
          </el-alert>

          <div class="fg-actions">
            <template v-if="isDraft">
              <el-button
                v-if="canManage"
                :loading="actionBusy === 'regenerate'"
                @click="regenerate"
              >
                重新生成
              </el-button>
              <el-button
                v-if="canManage"
                type="primary"
                :loading="actionBusy === 'save'"
                :disabled="!dirty || actionBusy !== null"
                @click="saveDraft"
              >
                保存草稿
              </el-button>
              <el-button v-if="canManage" :disabled="!dirty" @click="discardDraft">
                放弃调整
              </el-button>
              <el-button
                v-if="canManage"
                type="success"
                :loading="actionBusy === 'publish'"
                @click="publish"
              >
                公示
              </el-button>
            </template>
            <el-button v-if="isPublished && canManage" type="primary" @click="openSwap">
              等额互换
            </el-button>
            <el-button @click="pairingsDialog.visible = true">组对历史</el-button>
            <span v-if="isDraft && dirty" class="muted small">草稿有未保存调整</span>
            <span v-else-if="isDraft" class="muted small">
              点选球员后点目标组（或拖拽）调整；公示后锁定
            </span>
          </div>

          <div class="fg-editor">
            <div class="fg-groups">
              <div
                v-for="group in displayGroups"
                :key="group.groupNo"
                class="fg-group"
                :class="{ 'fg-group--target': isDraft && selectedPlayerId !== null }"
                @dragover.prevent
                @drop="onDrop(group.groupNo, $event)"
                @click="onGroupClick(group.groupNo)"
              >
                <div class="fg-group__head">
                  <strong>{{ fixedGroupName(group.groupNo) }}</strong>
                  <span class="muted small">{{ group.players.length }} 人</span>
                </div>
                <div
                  v-for="player in group.players"
                  :key="player.playerId"
                  class="fg-player"
                  :class="{ 'fg-player--selected': selectedPlayerId === player.playerId }"
                  :draggable="isDraft"
                  @click.stop="onPlayerClick(player.playerId)"
                  @dragstart="onDragStart(player.playerId, $event)"
                >
                  <div class="fg-player__head">
                    <span class="fg-player__name">{{ fixedGroupMemberLabel(player) }}</span>
                    <span class="muted small">{{ memberRole(player) }}</span>
                  </div>
                  <div class="fg-player__stats muted small">
                    出勤 {{ fixedGroupRateText(player.attendanceRate) }}（{{
                      player.attendancePresent
                    }}/{{ player.attendanceTotal }}） ·
                    <SkillStars :skill="player.star" /> · 胜率
                    {{ fixedGroupRateText(player.winRate) }} · 进球+助攻
                    {{ player.goals + player.assists }} · 排名 {{ player.rankNo }}
                  </div>
                </div>
                <div v-if="!group.players.length" class="muted small fg-empty">暂无成员</div>
              </div>
            </div>

            <div
              class="fg-pool"
              :class="{ 'fg-group--target': isDraft && selectedPlayerId !== null }"
              @dragover.prevent
              @drop="onDrop(null, $event)"
              @click="onPoolClick"
            >
              <div class="fg-group__head">
                <strong>机动池</strong>
                <span class="muted small">{{ displayPool.length }} 人</span>
              </div>
              <p class="muted small fg-pool__hint">
                比赛选组时按缺位位置与较少补入优先从机动池自动补位。
              </p>
              <div
                v-for="player in displayPool"
                :key="player.playerId"
                class="fg-player"
                :class="{ 'fg-player--selected': selectedPlayerId === player.playerId }"
                :draggable="isDraft"
                @click.stop="onPlayerClick(player.playerId)"
                @dragstart="onDragStart(player.playerId, $event)"
              >
                <div class="fg-player__head">
                  <span class="fg-player__name">{{ fixedGroupMemberLabel(player) }}</span>
                  <span class="muted small">{{ memberRole(player) }}</span>
                </div>
                <div class="fg-player__stats muted small">
                  出勤 {{ fixedGroupRateText(player.attendanceRate) }} ·
                  <SkillStars :skill="player.star" />
                  · 胜率 {{ fixedGroupRateText(player.winRate) }} · 排名 {{ player.rankNo }}
                </div>
              </div>
              <div v-if="!displayPool.length" class="muted small fg-empty">机动池为空</div>
            </div>
          </div>

          <h3 class="fg-section-title">统计快照</h3>
          <el-table :data="snapshotRows" size="small" stripe max-height="360">
            <el-table-column prop="rankNo" label="排名" width="70" />
            <el-table-column label="球员" min-width="150">
              <template #default="{ row }">{{ fixedGroupMemberLabel(row) }}</template>
            </el-table-column>
            <el-table-column prop="groupLabel" label="组别" width="90" />
            <el-table-column label="出勤率" width="110">
              <template #default="{ row }">
                {{ fixedGroupRateText(row.attendanceRate) }}
                <span class="muted small"
                  >（{{ row.attendancePresent }}/{{ row.attendanceTotal }}）</span
                >
              </template>
            </el-table-column>
            <el-table-column label="星级" width="90">
              <template #default="{ row }">
                <SkillStars :skill="row.star" />
              </template>
            </el-table-column>
            <el-table-column label="胜率" width="90">
              <template #default="{ row }">{{ fixedGroupRateText(row.winRate) }}</template>
            </el-table-column>
            <el-table-column label="进球+助攻" width="100">
              <template #default="{ row }">{{ row.goals + row.assists }}</template>
            </el-table-column>
          </el-table>
        </template>
      </div>
    </el-drawer>

    <el-dialog v-model="swapDialog.visible" title="等额互换" width="640px">
      <p class="muted small">
        仅允许已公示周期内固定组梯队成员跨组等额互换；互换后写入留痕，不发通知。
      </p>
      <el-form label-width="88px">
        <el-form-item label="换出">
          <div class="fg-swap-row">
            <el-select
              v-model="swapDialog.outGroupNo"
              placeholder="固定组"
              style="width: 150px"
              @change="onOutGroupChange"
            >
              <el-option
                v-for="group in swapGroups"
                :key="group.groupNo"
                :label="group.name"
                :value="group.groupNo"
              />
            </el-select>
            <el-select v-model="swapDialog.outPlayerId" placeholder="球员" style="width: 260px">
              <el-option
                v-for="player in swapOutPlayers"
                :key="player.playerId"
                :label="fixedGroupMemberLabel(player)"
                :value="player.playerId"
              />
            </el-select>
          </div>
        </el-form-item>
        <el-form-item label="换入">
          <div class="fg-swap-row">
            <el-select
              v-model="swapDialog.inGroupNo"
              placeholder="固定组"
              style="width: 150px"
              @change="onInGroupChange"
            >
              <el-option
                v-for="group in swapGroups"
                :key="group.groupNo"
                :label="group.name"
                :value="group.groupNo"
              />
            </el-select>
            <el-select v-model="swapDialog.inPlayerId" placeholder="球员" style="width: 260px">
              <el-option
                v-for="player in swapInPlayers"
                :key="player.playerId"
                :label="fixedGroupMemberLabel(player)"
                :value="player.playerId"
              />
            </el-select>
          </div>
        </el-form-item>
      </el-form>
      <div v-if="swapDialog.error" class="page-error">{{ swapDialog.error }}</div>
      <template #footer>
        <el-button @click="swapDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="swapDialog.submitting" @click="submitSwap">
          确认互换
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="pairingsDialog.visible" title="组对历史" width="760px">
      <p class="muted small">
        本季度比赛已使用的固定组搭配；比赛分组选择「按固定小组」策略时，可据此优先较少搭配的组合。
      </p>
      <div v-if="pairingCountRows.length" class="fg-pairing-counts">
        <el-tag v-for="row in pairingCountRows" :key="`${row.groupA}-${row.groupB}`" effect="plain">
          {{ fixedGroupName(row.groupA) }}–{{ fixedGroupName(row.groupB) }} × {{ row.count }}
        </el-tag>
      </div>
      <el-empty v-else description="本季度暂无组对记录" />
      <el-table v-if="pairings.length" :data="pairings" size="small" stripe>
        <el-table-column prop="matchTitle" label="比赛" min-width="180" show-overflow-tooltip />
        <el-table-column label="比赛时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.startAt) }}</template>
        </el-table-column>
        <el-table-column label="A 侧" width="130">
          <template #default="{ row }">
            {{ fixedGroupLabels(row.sideA) }}
          </template>
        </el-table-column>
        <el-table-column label="B 侧" width="130">
          <template #default="{ row }">
            {{ fixedGroupLabels(row.sideB) }}
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <el-dialog v-model="metaHelpVisible" title="字段说明" width="min(720px, 92vw)">
      <article v-for="rule in FIXED_GROUP_FIELD_HELP" :key="rule.title" class="fg-rule-card">
        <h4>{{ rule.title }}</h4>
        <p class="fg-rule-summary">{{ rule.summary }}</p>
        <ul class="fg-rule-points">
          <li v-for="point in rule.points" :key="point">{{ point }}</li>
        </ul>
      </article>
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

.page-error-inline {
  color: var(--el-color-danger);
  font-size: 12px;
}

.fg-detail {
  min-height: 320px;
}

.fg-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 28px;
  margin-bottom: 12px;
}

.fg-meta__item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.fg-meta__item--wide {
  min-width: 320px;
}

.fg-mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  word-break: break-all;
}

.fg-rule-card {
  padding: 14px 16px;
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius);
}

.fg-rule-card + .fg-rule-card {
  margin-top: 12px;
}

.fg-rule-card h4 {
  margin: 0;
  font-size: 14px;
}

.fg-rule-summary {
  margin: 8px 0;
  font-size: 13px;
}

.fg-rule-points {
  margin: 0;
  padding-left: 18px;
  color: var(--yh-muted);
  font-size: 12px;
  line-height: 1.7;
}

.fg-warnings {
  margin-bottom: 12px;
}

.fg-warning-list {
  margin: 0;
  padding-left: 18px;
}

.fg-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.fg-editor {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 280px;
  gap: 14px;
  align-items: start;
}

.fg-groups {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.fg-group,
.fg-pool {
  border: 1px solid var(--yh-line);
  border-radius: 10px;
  padding: 10px 12px;
  background: var(--yh-surface);
}

.fg-group--target {
  cursor: pointer;
  border-color: var(--el-color-primary-light-5);
}

.fg-group__head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 8px;
}

.fg-player {
  border: 1px solid var(--yh-line);
  border-radius: 8px;
  padding: 6px 8px;
  margin-bottom: 6px;
  background: var(--yh-surface-soft);
}

.fg-player[draggable='true'] {
  cursor: grab;
}

.fg-player--selected {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 1px var(--el-color-primary);
}

.fg-player__head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}

.fg-player__name {
  font-weight: 600;
}

.fg-player__stats {
  margin-top: 2px;
}

.fg-empty {
  padding: 4px 0;
}

.fg-pool__hint {
  margin: 0 0 8px;
}

.fg-section-title {
  margin: 20px 0 8px;
  font-size: 14px;
}

.fg-swap-row {
  display: flex;
  gap: 10px;
}

.fg-pairing-counts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

@media (max-width: 1100px) {
  .fg-editor {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 760px) {
  .fg-meta__item--wide {
    min-width: 0;
  }

  .fg-groups {
    grid-template-columns: minmax(0, 1fr);
  }

  .fg-swap-row {
    flex-direction: column;
  }

  .fg-swap-row :deep(.el-select) {
    width: 100% !important;
  }
}
</style>
