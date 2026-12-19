<script setup lang="ts">
import { isApiError, newIdempotencyKey } from '@yunhefc/api-client';
import { ATTENDANCE_MARK_ANY, REGISTRATION_REMOVE_ANY, hasPermission } from '@yunhefc/permissions';
import type {
  Attendance,
  AttendanceRow,
  MatchDetail,
  MatchSummary,
  Page,
  PlayerAdmin,
  RegistrationRow,
} from '@yunhefc/shared';
import {
  ATTENDANCE_STATUS_TEXT,
  MATCH_STATUS_CANCELLED,
  MATCH_STATUS_FINISHED,
  MATCH_STATUS_POSTPONED,
  REGISTRATION_STATUS_TEXT,
  adminAttendanceSourceText,
  formatDateTime,
  matchRegistrationAddable,
  playerLabel,
  positionText,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, ref } from 'vue';

import { api, publicApi } from '../api/client';
import MatchPicker from '../components/MatchPicker.vue';
import {
  removeRegistration as removeRegistrationApi,
  removeTempAttendance as removeTempAttendanceApi,
} from '../features/registrations/api';
import { collectAllPages } from '../features/paging/collect-pages';
import { useAddRegistrationDialog } from '../features/registrations/add-registration';
import { activeRegistrationPlayerIds } from '../features/registrations/candidates';
import { pickBulkCheckInTargets } from '../features/registrations/targets';
import { useSessionStore } from '../stores/session';

interface RosterGroup {
  key: string;
  title: string;
  rows: RegistrationRow[];
  allowMark: boolean;
  empty: string;
}

const session = useSessionStore();

const pickerRef = ref<InstanceType<typeof MatchPicker> | null>(null);
const selectedMatch = ref<MatchSummary | null>(null);
const selectedMatchId = ref<number | null>(null);
const registrations = ref<RegistrationRow[]>([]);
const attendance = ref<AttendanceRow[]>([]);
const loadingMatches = ref(true);
const loadingRoster = ref(false);
const error = ref('');
const actionBusy = ref<string | null>(null);

const tempDialogVisible = ref(false);
const tempPlayers = ref<PlayerAdmin[]>([]);
const tempPlayerId = ref<number | null>(null);
const tempLoading = ref(false);
const tempSubmitting = ref(false);

const matchStatus = computed(() => selectedMatch.value?.status ?? null);
const postponedOrCancelled = computed(
  () =>
    matchStatus.value === MATCH_STATUS_POSTPONED || matchStatus.value === MATCH_STATUS_CANCELLED,
);
const cancelled = computed(() => matchStatus.value === MATCH_STATUS_CANCELLED);
const hasAttendanceMarkPermission = computed(() =>
  hasPermission(session.permissions, ATTENDANCE_MARK_ANY),
);
const canMark = computed(() => !postponedOrCancelled.value && hasAttendanceMarkPermission.value);
const canRemove = computed(
  () =>
    hasPermission(session.permissions, REGISTRATION_REMOVE_ANY) &&
    matchStatus.value !== null &&
    matchStatus.value !== MATCH_STATUS_FINISHED &&
    matchStatus.value !== MATCH_STATUS_CANCELLED,
);
const canAddRegistration = computed(
  () =>
    hasPermission(session.permissions, REGISTRATION_REMOVE_ANY) &&
    matchRegistrationAddable(matchStatus.value),
);

const attendanceByPlayer = computed(
  () => new Map(attendance.value.map((item) => [item.player.id, item])),
);
const formalRows = computed(() =>
  registrations.value.filter((row) => row.type === 1 && row.status === 0),
);
const waitlistRows = computed(() => registrations.value.filter((row) => row.status === 1));
const guestRows = computed(() =>
  registrations.value.filter((row) => row.type === 0 && row.status === 0),
);
const tempRows = computed(() => attendance.value.filter((row) => row.status === 2));
const bulkCheckInTargets = computed(() =>
  pickBulkCheckInTargets(registrations.value, attendance.value),
);

const groups = computed<RosterGroup[]>(() => [
  {
    key: 'formal',
    title: '正式球员',
    rows: formalRows.value,
    allowMark: true,
    empty: '暂无正式球员报名',
  },
  {
    key: 'waitlist',
    title: '候补（正式）',
    rows: waitlistRows.value,
    allowMark: false,
    empty: '暂无候补',
  },
  {
    key: 'guest',
    title: '外挂球员',
    rows: guestRows.value,
    allowMark: true,
    empty: '暂无外挂报名',
  },
]);

function attendanceOf(row: RegistrationRow): AttendanceRow | undefined {
  return attendanceByPlayer.value.get(row.player.id);
}

function attendanceTagType(status: number): 'success' | 'danger' | 'warning' | 'info' {
  if (status === 0) {
    return 'success';
  }
  if (status === 1) {
    return 'danger';
  }
  return status === 2 ? 'warning' : 'info';
}

function registrationTagType(status: number): 'success' | 'warning' | 'info' {
  if (status === 0) {
    return 'success';
  }
  return status === 1 ? 'warning' : 'info';
}

async function refreshSelectedMatchSummary(matchId: number | null): Promise<void> {
  if (matchId === null) {
    return;
  }
  try {
    const detail = await publicApi.get<MatchDetail>(`/matches/${matchId}`);
    const target = selectedMatch.value;
    if (target && target.id === matchId) {
      target.capacity = detail.capacity;
      target.guestCapacity = detail.guestCapacity;
      target.waitlistCapacity = detail.waitlistCapacity;
      target.status = detail.status;
      target.statusLabel = detail.statusLabel;
      target.confirmedCount = detail.confirmedCount;
      target.guestCount = detail.guestCount;
      target.waitlistCount = detail.waitlistCount;
    }
  } catch {
    // 容量与状态只是统计辅助信息；失败时按未知展示。
  }
}

async function loadRoster(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null) {
    registrations.value = [];
    attendance.value = [];
    return;
  }
  loadingRoster.value = true;
  error.value = '';
  try {
    const [rosterRows, attendancePage] = await Promise.all([
      collectAllPages((page, pageSize) =>
        api.get<Page<RegistrationRow>>(`/matches/${matchId}/registrations`, {
          query: { page, pageSize },
        }),
      ),
      api.get<Page<AttendanceRow>>(`/matches/${matchId}/attendance`, {
        query: { page: 1, pageSize: 100 },
      }),
    ]);
    if (matchId !== selectedMatchId.value) {
      return;
    }
    registrations.value = rosterRows;
    attendance.value = attendancePage.items;
  } catch (caught) {
    if (matchId === selectedMatchId.value) {
      registrations.value = [];
      attendance.value = [];
      error.value = isApiError(caught) ? caught.message : '加载失败，请稍后重试';
    }
  } finally {
    if (matchId === selectedMatchId.value) {
      loadingRoster.value = false;
    }
  }
}

function onMatchChange(match: MatchSummary | null): void {
  error.value = '';
  selectedMatch.value = match;
  if (!match) {
    registrations.value = [];
    attendance.value = [];
    return;
  }
  void Promise.all([refreshSelectedMatchSummary(match.id), loadRoster()]);
}

function putAttendance(
  matchId: number,
  playerId: number,
  status: number,
): Promise<{ attendance: Attendance }> {
  return api.put<{ attendance: Attendance }>(
    `/matches/${matchId}/attendance/${playerId}`,
    { status },
    { idempotencyKey: newIdempotencyKey() },
  );
}

async function mark(row: RegistrationRow, status: number): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null || !canMark.value || actionBusy.value) {
    return;
  }
  const key = `mark:${row.player.id}`;
  actionBusy.value = key;
  try {
    await putAttendance(matchId, row.player.id, status);
    ElMessage.success('考勤已更新');
    await loadRoster();
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '考勤更新失败');
  } finally {
    if (actionBusy.value === key) {
      actionBusy.value = null;
    }
  }
}

async function bulkCheckIn(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null || loadingRoster.value || !canMark.value || actionBusy.value) {
    return;
  }
  const targets = bulkCheckInTargets.value;
  try {
    await ElMessageBox.confirm(
      `确认将 ${targets.length} 名未记录考勤的已确认报名球员（正式/外挂）标记为「正常」？已有考勤记录的球员不受影响。`,
      '一键签到',
      { type: 'warning', confirmButtonText: '签到', cancelButtonText: '取消' },
    );
  } catch {
    return;
  }

  actionBusy.value = 'bulk';
  try {
    const results = await Promise.allSettled(
      targets.map((row) => putAttendance(matchId, row.player.id, 0)),
    );
    const failed = results.filter((result) => result.status === 'rejected').length;
    if (failed === 0) {
      ElMessage.success(`已签到 ${targets.length} 人`);
    } else {
      ElMessage.warning(`已签到 ${targets.length - failed} 人，${failed} 人失败，请重试`);
    }
    await loadRoster();
  } finally {
    if (actionBusy.value === 'bulk') {
      actionBusy.value = null;
    }
  }
}

interface RemoveWithConfirmOptions {
  key: string;
  title: string;
  message: string;
  request: () => Promise<string>;
  refreshOnError?: boolean;
}

function tempRemoveKey(playerId: number): string {
  return `temp-remove:${playerId}`;
}

async function removeWithConfirm(options: RemoveWithConfirmOptions): Promise<void> {
  try {
    await ElMessageBox.confirm(options.message, options.title, {
      type: 'warning',
      confirmButtonText: '移除',
      cancelButtonText: '取消',
    });
  } catch {
    return;
  }
  actionBusy.value = options.key;
  try {
    ElMessage.success(await options.request());
    await loadRoster();
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '移除失败');
    if (options.refreshOnError) {
      await loadRoster();
    }
  } finally {
    if (actionBusy.value === options.key) {
      actionBusy.value = null;
    }
  }
}

async function removeRegistration(row: RegistrationRow): Promise<void> {
  if (!canRemove.value || actionBusy.value) {
    return;
  }
  await removeWithConfirm({
    key: `remove:${row.id}`,
    title: '移除报名',
    message: `确认移除 ${row.player.name} 的报名？若为已确认报名，候补会自动递补。`,
    request: async () => {
      const result = await removeRegistrationApi(row.id);
      const promotedName = result.promotedPlayerId
        ? registrations.value.find((item) => item.player.id === result.promotedPlayerId)?.player
            .name
        : undefined;
      return result.promoted ? `已移除，${promotedName ?? '候补球员'} 已递补` : '已移除，未触发递补';
    },
  });
}

async function removeTemp(row: AttendanceRow): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null || !canMark.value || actionBusy.value) {
    return;
  }
  const activeMatchId: number = matchId;
  await removeWithConfirm({
    key: tempRemoveKey(row.player.id),
    title: '移除临时到场',
    message: `确认移除 ${row.player.name} 的临时到场记录？移除后不再计入考勤到场。`,
    request: async () => {
      const result = await removeTempAttendanceApi(activeMatchId, row.player.id);
      return result.removed ? '已移除临时到场' : '该临时到场记录已不存在';
    },
    refreshOnError: true,
  });
}

const {
  dialog: addRegistrationDialog,
  open: openAddRegistration,
  submit: submitAddRegistration,
} = useAddRegistrationDialog({
  canOpen: () => selectedMatch.value !== null && canAddRegistration.value,
  matchId: () => selectedMatchId.value,
  registeredPlayerIds: () => activeRegistrationPlayerIds(registrations.value),
  onAdded: async () => {
    ElMessage.success('已补录报名');
    await loadRoster();
  },
  onConflictRefresh: async (conflict) => {
    if (conflict.kind === 'state') {
      await pickerRef.value?.reload();
      await refreshSelectedMatchSummary(selectedMatchId.value);
    }
    await loadRoster();
  },
});

async function openTempDialog(): Promise<void> {
  tempDialogVisible.value = true;
  tempPlayerId.value = null;
  tempLoading.value = true;
  try {
    const players = await api.get<Page<PlayerAdmin>>('/players', {
      query: { status: 1, page: 1, pageSize: 100 },
    });
    const confirmedIds = new Set(
      registrations.value.filter((row) => row.status === 0).map((row) => row.player.id),
    );
    const tempIds = new Set(tempRows.value.map((row) => row.player.id));
    tempPlayers.value = players.items.filter(
      (player) => !confirmedIds.has(player.id) && !tempIds.has(player.id),
    );
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '球员列表加载失败');
  } finally {
    tempLoading.value = false;
  }
}

async function submitTemp(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null || tempPlayerId.value === null || tempSubmitting.value) {
    return;
  }
  tempSubmitting.value = true;
  try {
    await api.post<{ attendance: Attendance }>(
      `/matches/${matchId}/attendance/temp`,
      { playerId: tempPlayerId.value },
      { idempotencyKey: newIdempotencyKey() },
    );
    ElMessage.success('已补录临时到场');
    tempDialogVisible.value = false;
    await loadRoster();
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '补录失败');
  } finally {
    tempSubmitting.value = false;
  }
}
</script>

<template>
  <section class="registrations-page">
    <div class="page-head">
      <div>
        <h2>报名 / 考勤</h2>
        <p class="muted">移除已确认报名会自动递补；临时到场不占名额。</p>
      </div>
      <div class="page-actions">
        <el-button
          v-if="selectedMatch && canAddRegistration"
          :disabled="loadingRoster || actionBusy !== null"
          @click="openAddRegistration"
        >
          补录球员
        </el-button>
        <el-button
          v-if="selectedMatch && hasAttendanceMarkPermission"
          type="primary"
          :loading="actionBusy === 'bulk'"
          :disabled="
            !canMark || loadingRoster || bulkCheckInTargets.length === 0 || actionBusy !== null
          "
          @click="bulkCheckIn"
        >
          一键签到
        </el-button>
      </div>
    </div>

    <MatchPicker
      ref="pickerRef"
      v-model="selectedMatchId"
      @change="onMatchChange"
      @update:loading="loadingMatches = $event"
      @load-error="error = $event"
    />

    <el-alert
      v-if="error"
      class="page-error"
      type="error"
      :title="error"
      :closable="false"
      show-icon
    >
      <el-button size="small" @click="pickerRef?.reload()">重试</el-button>
    </el-alert>

    <div v-loading="loadingRoster" class="page-body">
      <el-empty
        v-if="!loadingMatches && !selectedMatch"
        description="当前筛选下暂无比赛，试试调整赛季/日期/状态"
      >
        <RouterLink to="/matches">
          <el-button type="primary">去比赛管理</el-button>
        </RouterLink>
      </el-empty>

      <template v-else-if="selectedMatch">
        <div class="stat-cards">
          <div class="stat-card">
            <span>正式报名</span>
            <b>{{ formalRows.length }}</b>
            <small>{{ cancelled ? '已作废' : `名额 ${selectedMatch.capacity}` }}</small>
          </div>
          <div class="stat-card">
            <span>外挂报名</span>
            <b>{{ guestRows.length }}</b>
            <small>{{ cancelled ? '已作废' : `名额 ${selectedMatch.guestCapacity}` }}</small>
          </div>
          <div class="stat-card">
            <span>候补（正式）</span>
            <b>{{ waitlistRows.length }}</b>
            <small>{{ cancelled ? '已作废' : `上限 ${selectedMatch.waitlistCapacity}` }}</small>
          </div>
          <div v-if="!cancelled" class="stat-card">
            <span>临时到场</span>
            <b>{{ tempRows.length }}</b>
            <small>管理员补录</small>
          </div>
        </div>

        <el-alert
          v-if="cancelled"
          class="notice"
          type="warning"
          :closable="false"
          show-icon
          title="比赛已取消，报名记录保留但已作废，不计考勤。"
        />
        <el-alert
          v-else-if="matchStatus === MATCH_STATUS_POSTPONED"
          class="notice"
          type="info"
          :closable="false"
          show-icon
          title="比赛已延期，暂不可标记或补录考勤。"
        />

        <div v-loading="loadingRoster" class="roster-grid">
          <section v-for="group in groups" :key="group.key" class="roster-column">
            <header class="roster-head">
              <h3>{{ group.title }}</h3>
              <span class="muted">{{ group.rows.length }} 人</span>
            </header>

            <div v-if="!group.rows.length" class="empty-inline">{{ group.empty }}</div>

            <div v-for="row in group.rows" :key="row.id" class="roster-row">
              <div class="roster-player">
                <strong>{{ row.player.name }}</strong>
                <small>
                  #{{ row.player.jersey ?? '—' }} · {{ positionText(row.player.position) }}
                </small>
              </div>

              <div class="roster-badges">
                <el-tag size="small" :type="registrationTagType(row.status)" effect="light">
                  {{ REGISTRATION_STATUS_TEXT[row.status] }}
                </el-tag>
                <el-tag
                  v-if="attendanceOf(row)"
                  class="attendance-state"
                  size="small"
                  :type="attendanceTagType(attendanceOf(row)!.status)"
                  effect="light"
                >
                  {{ ATTENDANCE_STATUS_TEXT[attendanceOf(row)!.status] }} ·
                  {{ adminAttendanceSourceText(attendanceOf(row)!.status, attendanceOf(row)!.source) }}
                </el-tag>
                <span v-else class="muted small">未记录</span>
              </div>

              <div class="roster-actions">
                <el-button-group v-if="group.allowMark">
                  <el-button
                    size="small"
                    :type="attendanceOf(row)?.status === 0 ? 'primary' : 'default'"
                    :disabled="!canMark"
                    :loading="actionBusy === `mark:${row.player.id}`"
                    @click="mark(row, 0)"
                  >
                    正常
                  </el-button>
                  <el-button
                    size="small"
                    :type="attendanceOf(row)?.status === 1 ? 'danger' : 'default'"
                    :disabled="!canMark"
                    :loading="actionBusy === `mark:${row.player.id}`"
                    @click="mark(row, 1)"
                  >
                    缺勤
                  </el-button>
                </el-button-group>
                <el-button
                  v-if="canRemove"
                  size="small"
                  type="danger"
                  plain
                  :loading="actionBusy === `remove:${row.id}`"
                  @click="removeRegistration(row)"
                >
                  移除
                </el-button>
              </div>
            </div>
          </section>
        </div>

        <section v-if="!cancelled" class="temp-card">
          <header class="roster-head">
            <h3>临时到场</h3>
            <el-button v-if="canMark" size="small" @click="openTempDialog">
              + 补录临时到场
            </el-button>
          </header>
          <div v-if="!tempRows.length" class="empty-inline">暂无临时到场</div>
          <div v-for="row in tempRows" :key="row.id" class="temp-row">
            <strong>{{ row.player.name }}</strong>
            <span class="muted small">
              #{{ row.player.jersey ?? '—' }} · {{ positionText(row.player.position) }}
            </span>
            <el-tag size="small" type="warning" effect="light">
              临时到场 · {{ adminAttendanceSourceText(row.status, row.source) }}
            </el-tag>
            <span class="muted small">{{ formatDateTime(row.recordedAt) }}</span>
            <el-button
              v-if="canMark"
              class="temp-remove"
              size="small"
              type="danger"
              plain
              :loading="actionBusy === tempRemoveKey(row.player.id)"
              @click="removeTemp(row)"
            >
              移除
            </el-button>
          </div>
        </section>
      </template>
    </div>

    <el-dialog v-model="tempDialogVisible" title="补录临时到场" width="480px">
      <div v-loading="tempLoading">
        <el-select
          v-model="tempPlayerId"
          filterable
          placeholder="选择未确认报名的本队球员"
          style="width: 100%"
          :no-data-text="'没有可补录的球员'"
        >
          <el-option
            v-for="player in tempPlayers"
            :key="player.id"
            :value="player.id"
            :label="`${player.name}${player.jersey === null || player.jersey === undefined ? '' : ` #${player.jersey}`} · ${positionText(player.position)}`"
          />
        </el-select>
        <p class="hint">仅可补录本队未注销且本场无确认报名的球员；临时到场不占名额、不计缺勤。</p>
      </div>
      <template #footer>
        <el-button @click="tempDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :disabled="tempPlayerId === null"
          :loading="tempSubmitting"
          @click="submitTemp"
        >
          补录
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="addRegistrationDialog.visible" title="补录球员报名" width="480px">
      <div v-loading="addRegistrationDialog.loading">
        <el-form label-width="80px">
          <el-form-item label="球员">
            <el-select
              v-model="addRegistrationDialog.playerId"
              filterable
              placeholder="选择本队正式球员"
              style="width: 100%"
              :no-data-text="'没有可补录的球员'"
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
.registrations-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.page-actions {
  display: flex;
  gap: 8px;
}

.page-body {
  min-height: 160px;
}

.stat-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.stat-card span {
  color: var(--yh-muted);
  font-size: 11px;
}

.stat-card b {
  font-size: 26px;
  letter-spacing: -0.04em;
  line-height: 1.1;
}

.stat-card small {
  color: var(--yh-muted);
  font-size: 11px;
}

.notice {
  margin-bottom: 16px;
}

.roster-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.roster-column,
.temp-card {
  padding: 16px;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius);
  box-shadow: var(--yh-shadow-sm);
}

.roster-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.roster-head h3 {
  margin: 0;
  font-size: 15px;
}

.roster-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  padding: 10px 0;
  border-bottom: 1px solid var(--yh-line);
}

.roster-row:last-child {
  border-bottom: none;
}

.roster-player {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 110px;
}

.roster-player small {
  color: var(--yh-muted);
  font-size: 12px;
}

.roster-badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.roster-actions {
  display: flex;
  gap: 6px;
  margin-left: auto;
}

.temp-card {
  margin-top: 16px;
}

.temp-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  padding: 8px 0;
  border-bottom: 1px solid var(--yh-line);
}

.temp-row:last-child {
  border-bottom: none;
}

.temp-remove {
  margin-left: auto;
}

@media (max-width: 1000px) {
  .roster-grid {
    grid-template-columns: 1fr;
  }
}
</style>
