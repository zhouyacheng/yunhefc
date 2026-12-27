<script setup lang="ts">
import {
  ERROR_CODES,
  describeError,
  isApiError,
  newIdempotencyKey,
  resolveWriteConflict,
} from '@yunhefc/api-client';
import {
  EVENT_DELETE_ANY,
  EVENT_EDIT_ANY,
  GROUPING_VIEW_ANY,
  MATCH_VIEW_ANY,
  hasPermission,
} from '@yunhefc/permissions';
import type {
  DerivedScore,
  EventCreate,
  EventDeleteResult,
  EventHalf,
  EventTeam,
  EventTimeline,
  EventType,
  EventUpdate,
  GroupingAdmin,
  MatchAdmin,
  MatchDetail,
  MatchEvent,
  MatchSummary,
  Page,
  RegistrationRow,
  ScoreResponse,
} from '@yunhefc/shared';
import {
  EVENT_HALF_TEXT,
  EVENT_TYPE_TEXT,
  MATCH_STATUS_CANCELLED,
  MATCH_STATUS_POSTPONED,
  MATCH_STATUS_TEXT,
  eventHalfText,
  eventTeamRoster,
  eventTypeText,
  isInternalMatchType,
  isOpponentLineupSide,
  playerLabel,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, reactive, ref, watch } from 'vue';

import { api, publicApi } from '../api/client';
import MatchPicker from '../components/MatchPicker.vue';
import EventCard from '../features/events/EventCard.vue';
import { useSessionStore } from '../stores/session';

const session = useSessionStore();

const pickerRef = ref<InstanceType<typeof MatchPicker> | null>(null);
/** 事件页只依赖 MatchSummary 字段；version 由 MAT-09/MAT-03 详情补齐（公开列表不带）。 */
type EventMatch = MatchSummary & { version?: number };
const selectedMatch = ref<EventMatch | null>(null);
const selectedMatchId = ref<number | null>(null);
const loadingMatches = ref(true);
const error = ref('');

const events = ref<MatchEvent[]>([]);
const derived = ref<DerivedScore | null>(null);
const loadingTimeline = ref(false);
const timelineError = ref('');

const roster = ref<RegistrationRow[]>([]);
const rosterError = ref('');
const loadingRoster = ref(false);
const grouping = ref<GroupingAdmin | null>(null);

const scoreHome = ref<number | null>(0);
const scoreAway = ref<number | null>(0);
const scoreSaving = ref(false);

const dialogVisible = ref(false);
const editingEvent = ref<MatchEvent | null>(null);
const eventSubmitting = ref(false);
const eventFormError = ref('');
const selectorError = ref('');
const actionBusy = ref<string | null>(null);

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

const canEdit = computed(() => hasPermission(session.permissions, EVENT_EDIT_ANY));
const canDelete = computed(() => hasPermission(session.permissions, EVENT_DELETE_ANY));
/** 无 match:view:any 的事件管理者（正式球员）走公开赛程与 MAT-03 详情取 version。 */
const canViewAdminMatches = computed(() => hasPermission(session.permissions, MATCH_VIEW_ANY));
const matchSource = computed<'public' | 'admin'>(() =>
  canViewAdminMatches.value ? 'admin' : 'public',
);
const readOnly = computed(
  () =>
    selectedMatch.value?.status === MATCH_STATUS_CANCELLED ||
    selectedMatch.value?.status === MATCH_STATUS_POSTPONED,
);

const typeOptions = Object.entries(EVENT_TYPE_TEXT).map(([value, label]) => ({
  value: Number(value) as EventType,
  label,
}));
const halfOptions = Object.entries(EVENT_HALF_TEXT).map(([value, label]) => ({
  value: Number(value) as EventHalf,
  label,
}));

const teamOptions = computed(() => {
  const match = selectedMatch.value;
  return [
    { value: 0 as EventTeam, label: match?.homeTeamName ?? '主队' },
    { value: 1 as EventTeam, label: match?.awayTeamName ?? '客队' },
  ];
});

const rosterPlayers = computed(() =>
  roster.value
    .filter((row) => row.status === 0)
    .map((row) => row.player)
    .filter((player, index, all) => all.findIndex((item) => item.id === player.id) === index),
);

const canViewGrouping = computed(() => hasPermission(session.permissions, GROUPING_VIEW_ANY));
const internalMatch = computed(() => isInternalMatchType(selectedMatch.value?.type));
const savedGrouping = computed(() =>
  internalMatch.value && grouping.value?.savedAt ? grouping.value : null,
);
const opponentTeam = computed(() => isOpponentLineupSide(selectedMatch.value, form.team));
const emptyTeamHint = computed(() => {
  if (opponentTeam.value) {
    return '对手方无球员资料';
  }
  if (savedGrouping.value) {
    return '该队暂无已确认的分组成员，请到 B06 重新生成分组';
  }
  return '该队暂无可选球员';
});
const eventTeamPlayers = computed(() =>
  eventTeamRoster({
    match: selectedMatch.value,
    team: form.team,
    confirmed: rosterPlayers.value,
    grouping: grouping.value,
  }),
);

watch(
  () => form.team,
  () => {
    if (!dialogVisible.value) {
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

const hasScoringEvents = computed(() => derived.value !== null);

const derivedScoreText = computed(() =>
  derived.value ? `${derived.value.scoreHome} : ${derived.value.scoreAway}` : '—',
);

function eventPlayerLabel(event: MatchEvent): string {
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

function teamName(team: EventTeam): string {
  const match = selectedMatch.value;
  if (!match) {
    return team === 0 ? '主队' : '客队';
  }
  return team === 0 ? match.homeTeamName : match.awayTeamName;
}

function eventSide(team: EventTeam): 'home' | 'away' {
  return team === 0 ? 'home' : 'away';
}

/** 事件页冲突刷新原语：重载比赛选择器（各消费点保持 picker reload 现行为）。 */
async function reloadPicker(): Promise<void> {
  await pickerRef.value?.reload();
}

function syncScoreInputs(): void {
  if (derived.value) {
    scoreHome.value = derived.value.scoreHome;
    scoreAway.value = derived.value.scoreAway;
    return;
  }
  const match = selectedMatch.value;
  scoreHome.value = match?.scoreHome ?? 0;
  scoreAway.value = match?.scoreAway ?? 0;
}

async function refreshSelectedMatchSummary(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null) {
    return;
  }
  try {
    // 无 match:view:any 的事件管理者走公开详情（MAT-03），其 version 与比分可直接使用。
    const detail: EventMatch = canViewAdminMatches.value
      ? await api.get<MatchAdmin>(`/matches/${matchId}`)
      : await publicApi.get<MatchDetail>(`/matches/${matchId}`);
    if (matchId !== selectedMatchId.value) {
      return;
    }
    selectedMatch.value = detail;
    pickerRef.value?.updateSummary(detail);
    syncScoreInputs();
  } catch {
    // 摘要刷新失败不阻断时间线；下次切换或保存时会重新拉取。
  }
}

async function refreshSelected(): Promise<void> {
  syncScoreInputs();
  // 切换比赛时先清空上一场数据，避免慢请求期间展示错误的推导比分与时间线。
  events.value = [];
  derived.value = null;
  timelineError.value = '';
  roster.value = [];
  rosterError.value = '';
  grouping.value = null;
  await Promise.all([loadTimeline(), loadRoster(), loadGrouping()]);
  if (!canViewAdminMatches.value) {
    // 公开赛程列表不带 version，切换后补一次详情，比分录入才能带对乐观锁版本。
    await refreshSelectedMatchSummary();
  }
}

function onMatchChange(match: MatchSummary | null): void {
  error.value = '';
  selectedMatch.value = match;
  void refreshSelected();
}

async function loadTimeline(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null) {
    events.value = [];
    derived.value = null;
    return;
  }
  loadingTimeline.value = true;
  timelineError.value = '';
  try {
    const timeline = await publicApi.get<EventTimeline>(`/matches/${matchId}/events`);
    if (matchId !== selectedMatchId.value) {
      return;
    }
    events.value = timeline.items;
    derived.value = timeline.derivedScore ?? null;
    syncScoreInputs();
  } catch (caught) {
    if (matchId === selectedMatchId.value) {
      events.value = [];
      derived.value = null;
      syncScoreInputs();
      timelineError.value = isApiError(caught) ? caught.message : '事件加载失败，请稍后重试';
    }
  } finally {
    if (matchId === selectedMatchId.value) {
      loadingTimeline.value = false;
    }
  }
}

async function loadRoster(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null) {
    roster.value = [];
    return;
  }
  loadingRoster.value = true;
  rosterError.value = '';
  try {
    const result = await api.get<Page<RegistrationRow>>(`/matches/${matchId}/registrations`, {
      query: { status: 0, page: 1, pageSize: 100 },
    });
    if (matchId === selectedMatchId.value) {
      roster.value = result.items;
    }
  } catch (caught) {
    if (matchId === selectedMatchId.value) {
      roster.value = [];
      rosterError.value = isApiError(caught) ? caught.message : '名单加载失败';
    }
  } finally {
    if (matchId === selectedMatchId.value) {
      loadingRoster.value = false;
    }
  }
}

async function loadGrouping(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null || !internalMatch.value || !canViewGrouping.value) {
    grouping.value = null;
    return;
  }
  try {
    const result = await api.get<GroupingAdmin>(`/matches/${matchId}/grouping`);
    if (matchId === selectedMatchId.value) {
      grouping.value = result;
    }
  } catch {
    if (matchId === selectedMatchId.value) {
      grouping.value = null;
    }
  }
}

async function saveScore(): Promise<void> {
  const match = selectedMatch.value;
  if (
    !match ||
    typeof match.version !== 'number' ||
    readOnly.value ||
    hasScoringEvents.value ||
    scoreSaving.value
  ) {
    return;
  }
  const home = scoreHome.value;
  const away = scoreAway.value;
  if (
    home === null ||
    away === null ||
    !Number.isInteger(home) ||
    !Number.isInteger(away) ||
    home < 0 ||
    away < 0 ||
    home > 255 ||
    away > 255
  ) {
    ElMessage.error('比分必须为 0–255 的整数');
    return;
  }
  scoreSaving.value = true;
  try {
    const response = await api.patch<ScoreResponse>(
      `/matches/${match.id}/score`,
      { scoreHome: home, scoreAway: away, version: match.version },
      { idempotencyKey: newIdempotencyKey() },
    );
    // 服务端版本固定 +1；用响应就地更新，避免重拉整页比赛与时间线。
    match.scoreHome = response.score.scoreHome;
    match.scoreAway = response.score.scoreAway;
    match.version += 1;
    syncScoreInputs();
    ElMessage.success('比分已保存');
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '比分保存失败');
    if (isApiError(caught) && caught.code === ERROR_CODES.BUSINESS_RULE_VIOLATION) {
      await Promise.all([refreshSelectedMatchSummary(), loadTimeline()]);
    } else {
      await resolveWriteConflict(caught, 'event', reloadPicker);
    }
  } finally {
    scoreSaving.value = false;
  }
}

function resetForm(): void {
  form.type = 0;
  form.team = internalMatch.value ? 0 : ((selectedMatch.value?.ourSide ?? 0) as EventTeam);
  form.playerId = null;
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
  if (readOnly.value) {
    return;
  }
  editingEvent.value = null;
  resetForm();
  // 弹窗打开前刷新名单与分组，避免展示已被移除或遗漏的确认报名球员。
  await Promise.all([loadRoster(), loadGrouping()]);
  dialogVisible.value = true;
}

async function openEdit(event: MatchEvent): Promise<void> {
  if (readOnly.value) {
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
  await Promise.all([loadRoster(), loadGrouping()]);
  dialogVisible.value = true;
}

function eventPayload(): EventCreate {
  const substitution = form.type === 2;
  const goal = form.type === 0;
  // 显式 null 表示清空；避免 undefined 被 JSON 丢弃后退化为“未提供”。
  return {
    type: form.type,
    team: form.team,
    playerId: substitution ? null : (form.playerId ?? null),
    assistPlayerId: goal ? (form.assistPlayerId ?? null) : null,
    inPlayerId: substitution ? (form.inPlayerId ?? null) : null,
    outPlayerId: substitution ? (form.outPlayerId ?? null) : null,
    minute: form.minute ?? 0,
    half: form.half,
    penalty: goal ? form.penalty : false,
  };
}

function validateForm(): string {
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
  const matchId = selectedMatchId.value;
  if (matchId === null || eventSubmitting.value || readOnly.value) {
    return;
  }
  const message = validateForm();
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
    dialogVisible.value = false;
    ElMessage.success(editingEvent.value ? '事件已更新' : '事件已录入');
    await Promise.all([loadTimeline(), refreshSelectedMatchSummary()]);
  } catch (caught) {
    if (isApiError(caught) && caught.code === ERROR_CODES.GROUPING_MISMATCH) {
      // 行内提示违规字段与球员，并引导到 B06 重新生成分组。
      selectorError.value = caught.message;
      return;
    }
    const conflict = await resolveWriteConflict(caught, 'event', reloadPicker);
    if (conflict) {
      dialogVisible.value = false;
      ElMessage.error(describeError(caught, '状态或版本已变更，请重试'));
      return;
    }
    eventFormError.value = isApiError(caught) ? caught.message : '事件保存失败，请稍后重试';
  } finally {
    eventSubmitting.value = false;
  }
}

async function deleteEvent(event: MatchEvent): Promise<void> {
  if (readOnly.value || actionBusy.value) {
    return;
  }
  try {
    await ElMessageBox.confirm('删除后时间线与推导比分不再计入，原记录仍可追溯。', '删除事件', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    });
  } catch {
    return;
  }
  const key = `delete:${event.id}`;
  actionBusy.value = key;
  try {
    await api.delete<EventDeleteResult>(
      `/events/${event.id}`,
      { version: event.version },
      {
        idempotencyKey: newIdempotencyKey(),
      },
    );
    ElMessage.success('事件已删除');
    await Promise.all([loadTimeline(), refreshSelectedMatchSummary()]);
  } catch (caught) {
    ElMessage.error(isApiError(caught) ? caught.message : '删除失败');
    await resolveWriteConflict(caught, 'event', reloadPicker);
  } finally {
    if (actionBusy.value === key) {
      actionBusy.value = null;
    }
  }
}
</script>

<template>
  <section class="events-page">
    <div class="page-head">
      <div>
        <h2>事件 / 比分</h2>
        <p class="muted">
          有进球/乌龙事件时比分按事件推导；无计分事件时可录入比分。已取消/已延期比赛只读。
        </p>
      </div>
    </div>

    <MatchPicker
      ref="pickerRef"
      v-model="selectedMatchId"
      :source="matchSource"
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

    <div v-loading="loadingTimeline || loadingRoster" class="page-body">
      <el-empty
        v-if="!loadingMatches && !selectedMatch"
        description="当前筛选下暂无比赛，试试调整赛季/日期/状态"
      >
        <RouterLink to="/matches">
          <el-button type="primary">去比赛管理</el-button>
        </RouterLink>
      </el-empty>

      <template v-else-if="selectedMatch">
        <el-alert
          v-if="readOnly"
          class="notice"
          type="warning"
          :closable="false"
          show-icon
          title="比赛已取消或已延期，事件与比分只读。"
        />

        <div class="board">
          <section class="card score-card">
            <header class="card-head">
              <h3>比分</h3>
              <el-tag size="small" effect="light">{{
                MATCH_STATUS_TEXT[selectedMatch.status]
              }}</el-tag>
            </header>

            <div v-if="hasScoringEvents" class="score-row score-row--readonly">
              <span class="team-name">{{ selectedMatch.homeTeamName }}</span>
              <strong class="score-final">{{ derivedScoreText }}</strong>
              <span class="team-name">{{ selectedMatch.awayTeamName }}</span>
            </div>
            <div v-else class="score-row">
              <span class="team-name">{{ selectedMatch.homeTeamName }}</span>
              <el-input-number
                v-model="scoreHome"
                :min="0"
                :max="255"
                :disabled="readOnly"
                controls-position="right"
              />
              <span class="score-colon">:</span>
              <el-input-number
                v-model="scoreAway"
                :min="0"
                :max="255"
                :disabled="readOnly"
                controls-position="right"
              />
              <span class="team-name">{{ selectedMatch.awayTeamName }}</span>
            </div>

            <p v-if="hasScoringEvents" class="hint">
              已按进球/乌龙事件推导比分；如需修改，请编辑或删除计分事件。
            </p>

            <el-button
              v-if="!hasScoringEvents"
              type="primary"
              :disabled="readOnly || !canEdit"
              :loading="scoreSaving"
              @click="saveScore"
            >
              保存比分
            </el-button>
          </section>

          <section class="card timeline-card">
            <header class="card-head">
              <h3>事件时间线</h3>
              <el-button
                size="small"
                type="primary"
                :disabled="readOnly || !canEdit"
                @click="openCreate"
              >
                + 录入事件
              </el-button>
            </header>

            <p v-if="rosterError" class="hint hint--warning">{{ rosterError }}</p>

            <div v-loading="loadingTimeline" class="timeline">
              <el-alert
                v-if="timelineError"
                type="error"
                :title="timelineError"
                :closable="false"
                show-icon
              >
                <el-button size="small" @click="loadTimeline">重试</el-button>
              </el-alert>
              <el-empty
                v-else-if="!loadingTimeline && !events.length"
                description="还没有事件记录"
              />
              <div v-else class="team-timeline">
                <div class="timeline-head">
                  <span>{{ selectedMatch.homeTeamName }}</span>
                  <span class="muted small">时间</span>
                  <span>{{ selectedMatch.awayTeamName }}</span>
                </div>
                <div v-for="event in events" :key="event.id" class="event-row">
                  <div class="timeline-side" :class="`timeline-side--${eventSide(event.team)}`">
                    <EventCard
                      :side="eventSide(event.team)"
                      :type-text="eventTypeText(event.type)"
                      :detail-text="eventPlayerLabel(event)"
                      :team-text="teamName(event.team)"
                      :can-edit="canEdit"
                      :can-delete="canDelete"
                      :read-only="readOnly"
                      :deleting="actionBusy === `delete:${event.id}`"
                      @edit="openEdit(event)"
                      @delete="deleteEvent(event)"
                    />
                  </div>
                  <div class="timeline-axis">
                    <span class="timeline-time">
                      {{ eventHalfText(event.half) }} {{ event.minute }}'
                    </span>
                    <span class="timeline-dot" />
                  </div>
                </div>
              </div>
            </div>
          </section>
        </div>
      </template>
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="editingEvent ? '编辑事件' : '录入事件'"
      width="560px"
    >
      <el-form label-width="88px">
        <el-form-item label="类型">
          <el-select v-model="form.type">
            <el-option
              v-for="option in typeOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="球队">
          <el-radio-group v-model="form.team">
            <el-radio-button
              v-for="option in teamOptions"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }}
            </el-radio-button>
          </el-radio-group>
        </el-form-item>

        <template v-if="form.type === 2">
          <el-form-item label="换上球员">
            <el-select v-model="form.inPlayerId" filterable placeholder="选择换上球员">
              <el-option
                v-for="player in eventTeamPlayers"
                :key="player.id"
                :value="player.id"
                :label="playerLabel(player)"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="换下球员">
            <el-select v-model="form.outPlayerId" filterable placeholder="选择换下球员">
              <el-option
                v-for="player in eventTeamPlayers"
                :key="player.id"
                :value="player.id"
                :label="playerLabel(player)"
              />
            </el-select>
          </el-form-item>
        </template>

        <template v-else>
          <el-form-item label="球员">
            <el-select v-model="form.playerId" filterable placeholder="选择本场确认报名球员">
              <el-option
                v-for="player in eventTeamPlayers"
                :key="player.id"
                :value="player.id"
                :label="playerLabel(player)"
              />
            </el-select>
          </el-form-item>

          <template v-if="form.type === 0">
            <el-form-item label="助攻球员">
              <el-select v-model="form.assistPlayerId" filterable clearable placeholder="可选">
                <el-option
                  v-for="player in eventTeamPlayers"
                  :key="player.id"
                  :value="player.id"
                  :label="playerLabel(player)"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="点球">
              <el-switch v-model="form.penalty" />
            </el-form-item>
          </template>
        </template>

        <el-form-item label="半场">
          <el-radio-group v-model="form.half">
            <el-radio-button
              v-for="option in halfOptions"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }}
            </el-radio-button>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="分钟">
          <el-input-number v-model="form.minute" :min="1" :max="120" controls-position="right" />
        </el-form-item>

        <p v-if="selectorError" class="form-error selector-error" role="alert">
          {{ selectorError }}
          <router-link
            v-if="selectedMatchId !== null"
            class="selector-error__link"
            :to="{ path: '/grouping', query: { match: selectedMatchId } }"
          >
            去 B06 重新生成分组
          </router-link>
        </p>
        <p v-if="eventFormError" class="form-error">{{ eventFormError }}</p>
        <p v-if="!loadingRoster && !rosterPlayers.length" class="hint">
          本场暂无确认报名球员，请先到报名/考勤确认名单。
        </p>
        <p v-else-if="!eventTeamPlayers.length" class="hint">{{ emptyTeamHint }}</p>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="eventSubmitting" @click="submitEvent">
          保存事件
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<style scoped>
.events-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.page-body {
  min-height: 160px;
}

.notice {
  margin-bottom: 16px;
}

.board {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) minmax(0, 2fr);
  align-items: start;
  gap: 16px;
}

.card-head {
  align-items: center;
  margin-bottom: 12px;
}

.card-head h3 {
  margin: 0;
  font-size: 15px;
}

.score-row {
  display: grid;
  grid-template-columns: 1fr auto auto auto 1fr;
  align-items: center;
  gap: 8px;
}

.score-row .team-name {
  font-size: 13px;
  color: var(--yh-muted);
  text-align: center;
  white-space: nowrap;
}

.score-row .el-input-number {
  width: 90px;
}

.score-colon {
  font-weight: 700;
}

.score-final {
  grid-column: 2 / 5;
  text-align: center;
  font-size: 24px;
  font-weight: 700;
}

.timeline {
  min-height: 100px;
}

.team-timeline {
  display: flex;
  flex-direction: column;
}

.timeline-head {
  display: grid;
  grid-template-columns: 1fr 72px 1fr;
  gap: 8px;
  padding-bottom: 8px;
  color: var(--yh-muted);
  font-size: 12px;
  text-align: center;
  border-bottom: 1px dashed var(--yh-line);
}

.event-row {
  display: grid;
  grid-template-columns: 1fr 72px 1fr;
  gap: 8px;
  padding: 10px 0;
}

.timeline-side {
  display: flex;
  grid-row: 1;
}

.timeline-side--home {
  grid-column: 1;
}

.timeline-side--away {
  grid-column: 3;
  justify-content: flex-end;
}

.timeline-axis {
  position: relative;
  grid-row: 1;
  grid-column: 2;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.timeline-axis::before {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 50%;
  width: 2px;
  content: '';
  background: var(--yh-line);
  transform: translateX(-50%);
}

.timeline-time {
  position: relative;
  z-index: 1;
  padding: 1px 6px;
  color: var(--yh-muted);
  font-size: 11px;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: 999px;
}

.timeline-dot {
  position: relative;
  z-index: 1;
  width: 8px;
  height: 8px;
  background: var(--yh-green);
  border-radius: 50%;
}

.form-error {
  margin: 0 0 12px;
  color: var(--yh-red-ink);
  font-size: 12px;
}

.selector-error {
  padding: 8px 10px;
  background: var(--yh-red-soft);
  border-radius: 8px;
}

.selector-error__link {
  display: inline-block;
  margin-top: 4px;
  color: var(--yh-green);
  text-decoration: underline;
}

@media (max-width: 1000px) {
  .board {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 760px) {
  .score-row {
    grid-template-columns: minmax(0, 1fr) auto auto auto minmax(0, 1fr);
  }

  .score-row .team-name {
    white-space: normal;
    overflow-wrap: anywhere;
    line-height: 1.3;
  }

  .score-row .el-input-number {
    width: 84px;
  }
}
</style>
