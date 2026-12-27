<script setup lang="ts">
import { ERROR_CODES, isApiError, newIdempotencyKey, writeConflict } from '@yunhefc/api-client';
import { GROUPING_GENERATE_ANY, hasPermission } from '@yunhefc/permissions';
import type {
  FixedGroupCycleDetail,
  FixedGroupPairing,
  FixedGroupRef,
  GroupedPlayer,
  GroupingAdmin,
  GroupingClearResult,
  GroupingGenerateRequest,
  GroupingResponse,
  GroupingSaveRequest,
  GroupingSaveResponse,
  GroupingStrategy,
  GroupingTeam,
  GroupingTeams,
  MatchSummary,
  Page,
  RegistrationRow,
} from '@yunhefc/shared';
import {
  GROUPING_STRATEGY_TEXT,
  MATCH_STATUS_LOCKED,
  fixedGroupFillText,
  fixedGroupSideText,
  formatDateTime,
  formatSkill,
  groupingStrategyText,
  groupingTeamName,
  playerLabel,
  positionText,
  skillAriaLabel,
} from '@yunhefc/shared';
import { ElMessage, ElMessageBox } from 'element-plus';
import { computed, h, ref, watch } from 'vue';

import { api } from '../api/client';
import MatchPicker from '../components/MatchPicker.vue';
import SkillStars from '../components/SkillStars.vue';
import { getCycle, listCycles, listPairings } from '../features/fixedgroup/api';
import {
  buildGroupingAdjustRequest,
  captainsDirty,
  captainsFromTeams,
  clearMovedCaptain,
  setTeamCaptain,
  type GroupingCaptains,
} from '../features/grouping/captains';
import {
  decideFixedGroupLoad,
  fixedGroupSelectionError,
  loadPublishedFixedGroups,
  MAX_FIXED_GROUPS_PER_SIDE,
  pairingHint,
  pairingUsageCount,
  type FixedGroupSelection,
} from '../features/grouping/fixed-groups';
import {
  DEFAULT_GROUPING_STRATEGY,
  GROUPING_STRATEGY_RULES,
} from '../features/grouping/strategy-rules';
import { useSessionStore } from '../stores/session';

const session = useSessionStore();

const pickerRef = ref<InstanceType<typeof MatchPicker> | null>(null);
const selectedMatch = ref<MatchSummary | null>(null);
const selectedMatchId = ref<number | null>(null);
const grouping = ref<GroupingAdmin | null>(null);
const roster = ref<RegistrationRow[]>([]);
const loadingMatches = ref(true);
const loadingGrouping = ref(false);
const loadingRoster = ref(false);
const generating = ref(false);
const saving = ref(false);
const clearing = ref(false);
const draftTeams = ref<GroupingTeams>({ A: [], B: [] });
const draftCaptains = ref<GroupingCaptains>({ A: null, B: null });
const captainDialogTeam = ref<GroupingTeam | null>(null);
const captainDialogPlayerId = ref<number | null>(null);
const selectedPlayer = ref<{ playerId: number; team: GroupingTeam } | null>(null);
const selectedStrategy = ref<GroupingStrategy>(DEFAULT_GROUPING_STRATEGY);
const fixedSideA = ref<number[]>([]);
const fixedSideB = ref<number[]>([]);
const publishedCycle = ref<FixedGroupCycleDetail | null>(null);
const publishedPairings = ref<FixedGroupPairing[]>([]);
const loadingFixedGroups = ref(false);
const fixedGroupsError = ref('');
const fixedGroupsLoaded = ref(false);
const fixedGroupsQuarter = ref<string | null>(null);
const rulesVisible = ref(false);
const error = ref('');
const groupingError = ref('');
const rosterError = ref('');
const actionError = ref('');

const hasGrouping = computed(() =>
  Boolean(grouping.value && (grouping.value.teams.A.length || grouping.value.teams.B.length)),
);
const groupingReady = computed(() => grouping.value !== null);
const positionBuckets = [
  { key: 0, label: positionText(0) },
  { key: 1, label: positionText(1) },
  { key: 2, label: positionText(2) },
  { key: 3, label: positionText(3) },
  { key: -1, label: '位置未知' },
];
const canGenerate = computed(
  () =>
    hasPermission(session.permissions, GROUPING_GENERATE_ANY) &&
    selectedMatch.value?.status === MATCH_STATUS_LOCKED,
);
const generateDisabledReason = computed(() => {
  if (!selectedMatch.value) {
    return '';
  }
  if (!hasPermission(session.permissions, GROUPING_GENERATE_ANY)) {
    return '当前账号没有生成分组权限，只能只读查看。';
  }
  if (selectedMatch.value.status !== MATCH_STATUS_LOCKED) {
    return '比赛未锁定，无法生成分组。';
  }
  return '';
});
const groupingTeams: GroupingTeam[] = ['A', 'B'];

function normalizeStrategy(value: number | null | undefined): GroupingStrategy {
  return value === 1 ? 1 : value === 2 ? 2 : 0;
}

const publishedGroups = computed(() => publishedCycle.value?.groups ?? []);

const fixedSelection = computed<FixedGroupSelection>(() => ({
  A: fixedSideA.value,
  B: fixedSideB.value,
}));

const fixedSelectionError = computed(() => {
  if (selectedStrategy.value !== 2 || !publishedCycle.value) {
    return null;
  }
  return fixedGroupSelectionError(fixedSelection.value, publishedGroups.value);
});

/** 未开始选择时把同一提示当说明文案，避免红色告警。 */
const fixedSelectionTouched = computed(() => fixedSideA.value.length + fixedSideB.value.length > 0);

function selectedGroupRefs(ids: number[]): FixedGroupRef[] {
  const byId = new Map(publishedGroups.value.map((group) => [group.id, group]));
  return ids
    .map((id) => byId.get(id))
    .filter((group): group is NonNullable<typeof group> => group !== undefined);
}

const fixedSideTextsDraft = computed(() =>
  [
    fixedGroupSideText('A', selectedGroupRefs(fixedSideA.value)),
    fixedGroupSideText('B', selectedGroupRefs(fixedSideB.value)),
  ].filter((text) => text.length > 0),
);

function selectedGroupNos(ids: number[]): number[] {
  return selectedGroupRefs(ids).map((group) => group.groupNo);
}

const fixedPairingCount = computed(() =>
  pairingUsageCount(
    publishedPairings.value,
    selectedGroupNos(fixedSideA.value),
    selectedGroupNos(fixedSideB.value),
  ),
);

/** 选组面板的组对提示：A/B 均选组后显示。 */
const fixedDraftPairingText = computed(() =>
  fixedSideA.value.length > 0 && fixedSideB.value.length > 0
    ? pairingHint(fixedPairingCount.value)
    : '',
);

const fixedSideTexts = computed(() => {
  const fixed = grouping.value?.fixedGroups;
  if (!fixed) {
    return [];
  }
  return [fixedGroupSideText('A', fixed.A), fixedGroupSideText('B', fixed.B)].filter(
    (text) => text.length > 0,
  );
});
const fixedFillTexts = computed(() => (grouping.value?.fills ?? []).map(fixedGroupFillText));

/** 生成后按已落库的侧别固定组给出组对历史提示，不受当前勾选变化影响。 */
const fixedPairingText = computed(() => {
  const fixed = grouping.value?.fixedGroups;
  if (!fixed || !fixedGroupsLoaded.value) {
    return '';
  }
  const sideA = fixed.A.map((group) => group.groupNo);
  const sideB = fixed.B.map((group) => group.groupNo);
  return pairingHint(pairingUsageCount(publishedPairings.value, sideA, sideB));
});

const confirmedRoster = computed(() => {
  const seen = new Set<number>();
  return roster.value
    .filter((row) => row.status === 0)
    .filter((row) => {
      if (seen.has(row.player.id)) {
        return false;
      }
      seen.add(row.player.id);
      return true;
    });
});
const formalRoster = computed(() => confirmedRoster.value.filter((row) => row.type === 1));
const guestRoster = computed(() => confirmedRoster.value.filter((row) => row.type === 0));

function teamAssignments(teams: GroupingTeams): Map<number, GroupingTeam> {
  const map = new Map<number, GroupingTeam>();
  for (const team of groupingTeams) {
    for (const player of teams[team]) {
      map.set(player.playerId, team);
    }
  }
  return map;
}

const groupedTeamByPlayer = computed(() => teamAssignments(draftTeams.value));

const rosterByTeam = computed(() => ({
  A: confirmedRoster.value.filter((row) => groupedTeamByPlayer.value.get(row.player.id) === 'A'),
  B: confirmedRoster.value.filter((row) => groupedTeamByPlayer.value.get(row.player.id) === 'B'),
}));

const dirty = computed(() => {
  const saved = grouping.value;
  if (!saved) {
    return false;
  }
  const assignments = teamAssignments(saved.teams);
  const draftSize = draftTeams.value.A.length + draftTeams.value.B.length;
  if (draftSize !== assignments.size) {
    return true;
  }
  if (captainsDirty(saved.teams, draftCaptains.value)) {
    return true;
  }
  return groupingTeams.some((team) =>
    draftTeams.value[team].some((player) => assignments.get(player.playerId) !== team),
  );
});

watch(
  () => grouping.value,
  (value) => {
    draftTeams.value = value ? { A: [...value.teams.A], B: [...value.teams.B] } : { A: [], B: [] };
    draftCaptains.value = value ? captainsFromTeams(value.teams) : { A: null, B: null };
    selectedPlayer.value = null;
  },
  { immediate: true },
);
const ungroupedIds = computed(() => new Set(grouping.value?.ungroupedPlayerIds ?? []));
const candidateIds = computed(() => {
  const ids = new Set<number>(ungroupedIds.value);
  for (const id of groupedTeamByPlayer.value.keys()) {
    ids.add(id);
  }
  return ids;
});
const nonParticipating = computed(() =>
  groupingReady.value
    ? confirmedRoster.value.filter((row) => !candidateIds.value.has(row.player.id))
    : [],
);

const ungroupedPlayers = computed(() => {
  const byId = new Map(confirmedRoster.value.map((row) => [row.player.id, row.player]));
  return (grouping.value?.ungroupedPlayerIds ?? []).map((id) => ({
    id,
    name: byId.get(id)?.name ?? `球员#${id}`,
    jersey: byId.get(id)?.jersey ?? null,
    position: byId.get(id)?.position ?? -1,
  }));
});

function inBucket(position: number, bucket: number): boolean {
  return bucket === -1 ? position < 0 || position > 3 : position === bucket;
}

const positionRows = computed(() =>
  positionBuckets.map((bucket) => ({
    position: bucket.key,
    label: bucket.label,
    a: draftTeams.value.A.filter((player) => inBucket(player.position, bucket.key)).length,
    b: draftTeams.value.B.filter((player) => inBucket(player.position, bucket.key)).length,
  })),
);

const playerNameMap = computed(() => {
  const names = new Map<number, string>();
  if (grouping.value) {
    for (const team of groupingTeams) {
      grouping.value.teams[team].forEach((player) => names.set(player.playerId, player.name));
    }
  }
  confirmedRoster.value.forEach((row) => names.set(row.player.id, row.player.name));
  return names;
});

function playerNameOf(id: number): string {
  return playerNameMap.value.get(id) ?? `球员#${id}`;
}

const rosterDiffNames = computed(() => {
  const diff = grouping.value?.rosterDiff;
  if (!diff) {
    return { added: [], removed: [] };
  }
  return {
    added: diff.addedPlayerIds.map(playerNameOf),
    removed: diff.removedPlayerIds.map(playerNameOf),
  };
});

function teamScore(team: GroupingTeam): number {
  return draftTeams.value[team].reduce((total, player) => total + (player.finalScore ?? 0), 0);
}

function teamTotal(team: GroupingTeam): string {
  return teamScore(team).toFixed(2);
}

const teamDiff = computed(() => Math.abs(teamScore('A') - teamScore('B')).toFixed(2));

function playersByPosition(team: GroupingTeam, position: number): GroupedPlayer[] {
  return draftTeams.value[team].filter((player) => inBucket(player.position, position));
}

function rosterBadge(row: RegistrationRow): {
  label: string;
  type: 'success' | 'info' | 'warning';
} {
  if (!groupingReady.value) {
    return { label: '—', type: 'info' };
  }
  const team = groupedTeamByPlayer.value.get(row.player.id);
  if (team) {
    return { label: `${team} 队`, type: 'success' };
  }
  if (ungroupedIds.value.has(row.player.id)) {
    return { label: '未分组', type: 'warning' };
  }
  return { label: '不参与', type: 'info' };
}

async function refreshSelected(): Promise<void> {
  const matchId = selectedMatchId.value;
  grouping.value = null;
  roster.value = [];
  fixedSideA.value = [];
  fixedSideB.value = [];
  groupingError.value = '';
  rosterError.value = '';
  actionError.value = '';
  if (matchId === null) {
    resetFixedGroups();
    return;
  }
  if (selectedStrategy.value === 2) {
    void loadFixedGroups();
  }
  await Promise.all([loadGrouping(matchId), loadRoster(matchId)]);
}

/**
 * 按比赛开赛日所在季度加载已公示周期（FGR-02 → FGR-03）与组对历史（FGR-08）。
 * 并发调用复用同一请求；换季度或清空选择时递增请求序号，迟到的旧响应不再回填。
 */
let fixedGroupsTask: Promise<void> | null = null;
let fixedGroupsTaskQuarter: string | null = null;
let fixedGroupsRequest = 0;

function resetFixedGroups(): void {
  fixedGroupsRequest += 1;
  fixedGroupsTask = null;
  fixedGroupsTaskQuarter = null;
  loadingFixedGroups.value = false;
  publishedCycle.value = null;
  publishedPairings.value = [];
  fixedGroupsError.value = '';
  fixedGroupsLoaded.value = false;
  fixedGroupsQuarter.value = null;
}

function loadFixedGroups(force = false): Promise<void> {
  const decision = decideFixedGroupLoad(
    selectedMatch.value !== null,
    selectedMatch.value?.startAt ?? null,
  );
  const quarter = decision.quarter;
  if (!quarter) {
    resetFixedGroups();
    fixedGroupsLoaded.value = true;
    fixedGroupsError.value = decision.error;
    return Promise.resolve();
  }
  if (fixedGroupsTask && fixedGroupsTaskQuarter === quarter) {
    return fixedGroupsTask;
  }
  if (fixedGroupsLoaded.value && !force && fixedGroupsQuarter.value === quarter) {
    return Promise.resolve();
  }
  const request = (fixedGroupsRequest += 1);
  fixedGroupsTaskQuarter = quarter;
  fixedGroupsTask = (async () => {
    loadingFixedGroups.value = true;
    fixedGroupsError.value = '';
    try {
      const result = await loadPublishedFixedGroups(quarter, {
        listCycles,
        getCycle,
        listPairings,
      });
      if (request !== fixedGroupsRequest) {
        return;
      }
      publishedCycle.value = result.cycle;
      publishedPairings.value = result.pairings;
      fixedGroupsQuarter.value = quarter;
      fixedGroupsLoaded.value = true;
    } catch (caught) {
      if (request !== fixedGroupsRequest) {
        return;
      }
      publishedCycle.value = null;
      publishedPairings.value = [];
      fixedGroupsError.value = isApiError(caught) ? caught.message : '固定小组加载失败，请稍后重试';
    } finally {
      if (request === fixedGroupsRequest) {
        loadingFixedGroups.value = false;
        fixedGroupsTask = null;
        fixedGroupsTaskQuarter = null;
      }
    }
  })();
  return fixedGroupsTask;
}

function onFixedSideChange(side: GroupingTeam, values: Array<string | number | boolean>): void {
  const next = values.map((value) => Number(value));
  const target = side === 'A' ? fixedSideA : fixedSideB;
  if (next.length > MAX_FIXED_GROUPS_PER_SIDE) {
    ElMessage.warning(`每队最多选择 ${MAX_FIXED_GROUPS_PER_SIDE} 个固定组`);
    target.value = next.slice(0, MAX_FIXED_GROUPS_PER_SIDE);
    return;
  }
  target.value = next;
}

/** 读取已落库的侧别固定组，回填选组与组对提示（策略 2 才返回）。 */
function syncFixedSelection(view: GroupingAdmin | null): void {
  const fixed = view?.fixedGroups;
  if (!fixed) {
    return;
  }
  fixedSideA.value = fixed.A.map((group) => group.id);
  fixedSideB.value = fixed.B.map((group) => group.id);
}

watch(selectedStrategy, (value) => {
  if (value === 2 && selectedMatchId.value !== null) {
    void loadFixedGroups();
  }
});

function onMatchChange(match: MatchSummary | null): void {
  error.value = '';
  selectedMatch.value = match;
  void refreshSelected();
}

async function loadGrouping(matchId: number): Promise<void> {
  loadingGrouping.value = true;
  groupingError.value = '';
  try {
    const result = await api.get<GroupingAdmin>(`/matches/${matchId}/grouping`);
    if (matchId === selectedMatchId.value) {
      grouping.value = result;
      selectedStrategy.value = normalizeStrategy(result.strategy);
      syncFixedSelection(result);
    }
  } catch (caught) {
    if (matchId === selectedMatchId.value) {
      grouping.value = null;
      groupingError.value = isApiError(caught) ? caught.message : '分组加载失败';
    }
  } finally {
    if (matchId === selectedMatchId.value) {
      loadingGrouping.value = false;
    }
  }
}

async function loadRoster(matchId: number): Promise<void> {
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

async function confirmOverwrite(): Promise<boolean> {
  try {
    await ElMessageBox.confirm(
      `已有分组，重新生成会覆盖当前结果并清空保存状态（策略：${groupingStrategyText(
        selectedStrategy.value,
      )}）。`,
      '重新生成分组',
      {
        type: 'warning',
        confirmButtonText: '重新生成',
        cancelButtonText: '取消',
      },
    );
    return true;
  } catch {
    return false;
  }
}

/** 策略 2 生成前置：加载已公示周期并校验选组；其他策略返回 null。 */
async function fixedSelectionPrecondition(): Promise<string | null> {
  if (selectedStrategy.value !== 2) {
    return null;
  }
  await loadFixedGroups();
  return publishedCycle.value
    ? fixedGroupSelectionError(fixedSelection.value, publishedGroups.value)
    : fixedGroupsError.value || '比赛所在季度固定小组尚未公示，无法使用按固定小组策略。';
}

async function generate(confirm = false): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null || generating.value || !canGenerate.value) {
    return;
  }
  actionError.value = '';
  const selectionError = await fixedSelectionPrecondition();
  if (selectionError) {
    actionError.value = selectionError;
    return;
  }
  generating.value = true;
  try {
    const body: GroupingGenerateRequest = {
      strategy: selectedStrategy.value,
      ...(confirm ? { confirm: true } : {}),
      ...(selectedStrategy.value === 2
        ? { fixedGroups: { A: [...fixedSideA.value], B: [...fixedSideB.value] } }
        : {}),
    };
    const response = await api.post<GroupingResponse>(
      `/matches/${matchId}/grouping/generate`,
      body,
      { idempotencyKey: newIdempotencyKey() },
    );
    if (matchId === selectedMatchId.value) {
      grouping.value = response.grouping;
      selectedStrategy.value = normalizeStrategy(response.grouping.strategy);
      syncFixedSelection(response.grouping);
      ElMessage.success(confirm ? '分组已重新生成' : '分组已生成');
    }
  } catch (caught) {
    if (matchId !== selectedMatchId.value) {
      return;
    }
    if (isApiError(caught) && caught.code === ERROR_CODES.CONFIRM_REQUIRED) {
      generating.value = false;
      if (await confirmOverwrite()) {
        if (matchId === selectedMatchId.value) {
          await generate(true);
        }
      }
      return;
    }
    const message = isApiError(caught) ? caught.message : '生成分组失败';
    if (isApiError(caught) && caught.code === ERROR_CODES.MATCH_STATE_CONFLICT) {
      await pickerRef.value?.reload();
    }
    // 放在刷新之后，避免 refreshSelected 清空错误提示。
    actionError.value = message;
  } finally {
    generating.value = false;
  }
}

async function startGenerate(): Promise<void> {
  // 先校验选组，避免选组不合法时仍弹出覆盖确认。
  const selectionError = await fixedSelectionPrecondition();
  if (selectionError) {
    actionError.value = selectionError;
    return;
  }
  if (hasGrouping.value && !(await confirmOverwrite())) {
    return;
  }
  await generate(hasGrouping.value);
}

function toggleSelect(playerId: number, team: GroupingTeam): void {
  if (!canGenerate.value) {
    return;
  }
  selectedPlayer.value = selectedPlayer.value?.playerId === playerId ? null : { playerId, team };
}

const captainDialogVisible = computed({
  get: () => captainDialogTeam.value !== null,
  set: (visible: boolean) => {
    if (!visible) {
      closeCaptainDialog();
    }
  },
});

const captainDialogPlayers = computed(() =>
  captainDialogTeam.value ? draftTeams.value[captainDialogTeam.value] : [],
);

function closeCaptainDialog(): void {
  captainDialogTeam.value = null;
}

/** 打开该队队长选择弹窗（P-252）。 */
function openCaptainDialog(team: GroupingTeam): void {
  if (!canGenerate.value) {
    return;
  }
  captainDialogTeam.value = team;
  captainDialogPlayerId.value = draftCaptains.value[team];
}

function confirmCaptainDialog(): void {
  const team = captainDialogTeam.value;
  if (!team || !canGenerate.value) {
    return;
  }
  draftCaptains.value = setTeamCaptain(draftCaptains.value, team, captainDialogPlayerId.value);
  closeCaptainDialog();
}

function movePlayer(playerId: number, target: GroupingTeam): void {
  if (!canGenerate.value) {
    return;
  }
  const inA = draftTeams.value.A.some((player) => player.playerId === playerId);
  const inB = draftTeams.value.B.some((player) => player.playerId === playerId);
  if ((!inA && !inB) || (inA && target === 'A') || (inB && target === 'B')) {
    selectedPlayer.value = null;
    return;
  }
  const player = inA
    ? draftTeams.value.A.find((item) => item.playerId === playerId)
    : draftTeams.value.B.find((item) => item.playerId === playerId);
  if (!player) {
    return;
  }
  draftTeams.value = {
    A:
      target === 'A'
        ? [...draftTeams.value.A, player]
        : draftTeams.value.A.filter((item) => item.playerId !== playerId),
    B:
      target === 'B'
        ? [...draftTeams.value.B, player]
        : draftTeams.value.B.filter((item) => item.playerId !== playerId),
  };
  draftCaptains.value = clearMovedCaptain(draftCaptains.value, inA ? 'A' : 'B', playerId);
  selectedPlayer.value = null;
}

function onDragStart(event: DragEvent, player: GroupedPlayer, team: GroupingTeam): void {
  if (!canGenerate.value) {
    event.preventDefault();
    return;
  }
  selectedPlayer.value = { playerId: player.playerId, team };
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move';
    event.dataTransfer.setData('text/plain', String(player.playerId));
  }
}

function onDragOver(event: DragEvent): void {
  if (canGenerate.value) {
    event.preventDefault();
  }
}

function onColumnClick(event: MouseEvent, team: GroupingTeam): void {
  const selected = selectedPlayer.value;
  if (!canGenerate.value || !selected || selected.team === team) {
    return;
  }
  const target = event.target as HTMLElement | null;
  if (target?.closest('.group-player')) {
    return;
  }
  movePlayer(selected.playerId, team);
}

function onDrop(event: DragEvent, team: GroupingTeam): void {
  event.preventDefault();
  if (!canGenerate.value) {
    return;
  }
  const raw = event.dataTransfer?.getData('text/plain');
  const playerId = raw ? Number(raw) : selectedPlayer.value?.playerId;
  if (playerId !== undefined && Number.isInteger(playerId) && playerId > 0) {
    movePlayer(playerId, team);
  }
}

function resolvePlayerNames(ids: number[]): string {
  return ids.map(playerNameOf).join('、');
}

async function confirmSaveWarnings(view: GroupingAdmin): Promise<boolean> {
  const lines: string[] = [];
  const diff = view.rosterDiff;
  if (diff.changed) {
    const parts: string[] = [];
    if (diff.addedPlayerIds.length) {
      parts.push(`新增：${resolvePlayerNames(diff.addedPlayerIds)}`);
    }
    if (diff.removedPlayerIds.length) {
      parts.push(`移除：${resolvePlayerNames(diff.removedPlayerIds)}`);
    }
    lines.push(`本场确认名单已变化${parts.length ? `（${parts.join('；')}）` : ''}。`);
  }
  lines.push(...view.warnings);
  lines.push('保存后事件与阵容将按此分组约束，名单变化不会自动重算。');
  try {
    await ElMessageBox.confirm(
      h(
        'div',
        lines.map((line) => h('p', line)),
      ),
      '保存分组',
      { type: 'warning', confirmButtonText: '仍然保存', cancelButtonText: '取消' },
    );
    return true;
  } catch {
    return false;
  }
}

async function postSave(matchId: number, view: GroupingAdmin, confirm: boolean): Promise<void> {
  if (!view.rosterFingerprint) {
    throw new Error('分组缺少名单指纹');
  }
  const request: GroupingSaveRequest = {
    expectedFingerprint: view.rosterFingerprint,
    confirm,
  };
  const response = await api.post<GroupingSaveResponse>(
    `/matches/${matchId}/grouping/save`,
    request,
    { idempotencyKey: newIdempotencyKey() },
  );
  if (matchId === selectedMatchId.value) {
    grouping.value = { ...view, savedAt: response.savedAt };
    ElMessage.success('分组已保存');
  }
}

/** 分组域冲突（writeConflict 分类）：两码同 kind，按 conflict.code 分支；刷新原语不同，各自 await，不走统一 resolver。 */
async function handleGroupingError(caught: unknown): Promise<void> {
  const conflict = writeConflict(caught, 'grouping');
  if (conflict) {
    if (conflict.code === ERROR_CODES.GROUPING_FINGERPRINT_CONFLICT) {
      actionError.value = '本场确认名单已变化，请重新生成分组后再调整或保存。';
      if (selectedMatchId.value !== null) {
        await loadGrouping(selectedMatchId.value);
      }
      return;
    }
    const message = isApiError(caught) ? caught.message : '操作失败，请稍后重试';
    await pickerRef.value?.reload();
    // reload 经 refreshSelected 清空提示，因此在刷新后回填。
    actionError.value = message;
    return;
  }
  actionError.value = isApiError(caught) ? caught.message : '操作失败，请稍后重试';
}

async function saveGrouping(): Promise<void> {
  const matchId = selectedMatchId.value;
  const current = grouping.value;
  if (matchId === null || !current || saving.value || !canGenerate.value) {
    return;
  }
  saving.value = true;
  actionError.value = '';
  try {
    let working = current;
    if (dirty.value) {
      if (current.savedAt) {
        try {
          await ElMessageBox.confirm(
            '当前分组已保存；调整后将重新保存并覆盖已保存快照。是否继续？',
            '调整已保存分组',
            { type: 'warning', confirmButtonText: '继续调整', cancelButtonText: '取消' },
          );
        } catch {
          return;
        }
      }
      if (!current.rosterFingerprint) {
        actionError.value = '分组缺少名单指纹，请重新生成分组';
        return;
      }
      const body = buildGroupingAdjustRequest(
        current.rosterFingerprint,
        draftTeams.value,
        draftCaptains.value,
        Boolean(current.savedAt),
      );
      const adjusted = await api.patch<GroupingResponse>(`/matches/${matchId}/grouping`, body, {
        idempotencyKey: newIdempotencyKey(),
      });
      if (matchId !== selectedMatchId.value) {
        return;
      }
      grouping.value = adjusted.grouping;
      working = adjusted.grouping;
    }

    const confirm = working.warnings.length > 0 || working.rosterDiff.changed;
    if (confirm && !(await confirmSaveWarnings(working))) {
      return;
    }
    try {
      await postSave(matchId, working, confirm);
    } catch (caught) {
      if (matchId !== selectedMatchId.value) {
        return;
      }
      if (isApiError(caught) && caught.code === ERROR_CODES.CONFIRM_REQUIRED) {
        // 重新读取，确保确认框列出的是服务端当前警告/名单差异。
        await loadGrouping(matchId);
        if (matchId !== selectedMatchId.value) {
          return;
        }
        const latest = grouping.value ?? working;
        if (!(await confirmSaveWarnings(latest))) {
          return;
        }
        await postSave(matchId, latest, true);
      } else {
        throw caught;
      }
    }
  } catch (caught) {
    if (matchId === selectedMatchId.value) {
      await handleGroupingError(caught);
    }
  } finally {
    saving.value = false;
  }
}

async function clearGrouping(): Promise<void> {
  const matchId = selectedMatchId.value;
  if (matchId === null || clearing.value || !canGenerate.value || !hasGrouping.value) {
    return;
  }
  try {
    await ElMessageBox.confirm(
      '清除后将删除当前分组与保存快照，需要重新生成。是否继续？',
      '清除分组',
      { type: 'warning', confirmButtonText: '清除', cancelButtonText: '取消' },
    );
  } catch {
    return;
  }
  clearing.value = true;
  actionError.value = '';
  try {
    await api.delete<GroupingClearResult>(`/matches/${matchId}/grouping`, undefined, {
      idempotencyKey: newIdempotencyKey(),
    });
    if (matchId === selectedMatchId.value) {
      ElMessage.success('分组已清除');
      await loadGrouping(matchId);
    }
  } catch (caught) {
    if (matchId === selectedMatchId.value) {
      await handleGroupingError(caught);
    }
  } finally {
    clearing.value = false;
  }
}

function retryGrouping(): void {
  if (selectedMatchId.value !== null) {
    void loadGrouping(selectedMatchId.value);
  }
}
</script>

<template>
  <section class="grouping-page">
    <div class="page-head">
      <div>
        <h2>队内分组</h2>
        <p class="muted">仅队内赛/训练赛且已锁定；生成含随机因子，可多次重新生成。</p>
      </div>
    </div>

    <MatchPicker
      ref="pickerRef"
      v-model="selectedMatchId"
      internal-only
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

    <div v-loading="loadingGrouping || loadingRoster" class="page-body">
      <el-empty v-if="!loadingMatches && !selectedMatch" description="当前筛选下暂无队内赛/训练赛">
        <RouterLink to="/matches">
          <el-button type="primary">去比赛管理</el-button>
        </RouterLink>
      </el-empty>

      <template v-else-if="selectedMatch">
        <section class="toolbar card">
          <div>
            <strong>{{ selectedMatch.title }}</strong>
            <p v-if="grouping?.generatedAt" class="muted small">
              策略：{{ groupingStrategyText(grouping.strategy, grouping.strategyLabel) }} · 生成于
              {{ formatDateTime(grouping.generatedAt) }}
              <template v-if="grouping.savedAt">
                · 保存于 {{ formatDateTime(grouping.savedAt) }}
              </template>
              <template v-if="dirty"> · 有未保存调整</template>
            </p>
          </div>
          <div class="toolbar-actions">
            <el-button
              v-if="hasGrouping"
              :disabled="!canGenerate || saving || clearing"
              :loading="clearing"
              @click="clearGrouping"
            >
              清除分组
            </el-button>
            <el-button
              v-if="hasGrouping"
              type="primary"
              plain
              :disabled="!canGenerate || saving || clearing"
              :loading="saving"
              @click="saveGrouping"
            >
              保存分组
            </el-button>
            <el-select
              v-model="selectedStrategy"
              class="strategy-select"
              style="width: 208px"
              :disabled="!canGenerate || saving || generating"
              aria-label="分组策略"
            >
              <el-option
                v-for="(label, code) in GROUPING_STRATEGY_TEXT"
                :key="code"
                :value="Number(code)"
                :label="Number(code) === DEFAULT_GROUPING_STRATEGY ? `${label}（默认）` : label"
              />
            </el-select>
            <el-button link type="primary" @click="rulesVisible = true">规则说明</el-button>
            <el-button
              type="primary"
              :disabled="!canGenerate || saving"
              :loading="generating"
              @click="startGenerate"
            >
              {{ hasGrouping ? '重新生成' : '生成分组' }}
            </el-button>
          </div>
        </section>

        <section v-if="selectedStrategy === 2" class="card fixed-group-panel">
          <div class="fixed-group-panel__head">
            <h3>按固定小组</h3>
            <span v-if="publishedCycle" class="muted small">
              {{ publishedCycle.quarter }} · 公示
              {{ formatDateTime(publishedCycle.publishedAt) }}
            </span>
          </div>
          <p class="muted small">
            为 A/B 各选 1–{{ MAX_FIXED_GROUPS_PER_SIDE }} 个固定组（两侧互不重叠）；固定组成员缺席时从机动池按位置自动补位，生成后仍可拖拽调整。
          </p>

          <p v-if="loadingFixedGroups" class="muted">固定小组加载中…</p>
          <el-alert
            v-else-if="fixedGroupsError"
            type="error"
            :closable="false"
            show-icon
            :title="fixedGroupsError"
          >
            <el-button size="small" @click="loadFixedGroups(true)">重试</el-button>
          </el-alert>
          <el-alert
            v-else-if="!publishedCycle"
            type="warning"
            :closable="false"
            show-icon
            title="比赛所在季度固定小组尚未公示，无法使用按固定小组策略。"
          />

          <template v-else>
            <div class="fixed-side-grid">
              <div v-for="side in groupingTeams" :key="side" class="fixed-side">
                <h4>{{ side }} 队 · {{ groupingTeamName(selectedMatch, side) }}</h4>
                <el-checkbox-group
                  :model-value="side === 'A' ? fixedSideA : fixedSideB"
                  :disabled="!canGenerate"
                  @change="
                    (values: Array<string | number | boolean>) => onFixedSideChange(side, values)
                  "
                >
                  <el-checkbox
                    v-for="group in publishedGroups"
                    :key="group.id"
                    :value="group.id"
                    :disabled="(side === 'A' ? fixedSideB : fixedSideA).includes(group.id)"
                    class="fixed-group-option"
                  >
                    <strong>{{ group.name }}</strong>
                    <span class="muted small">
                      {{ group.members.map((member) => member.name).join('、') }}
                    </span>
                  </el-checkbox>
                </el-checkbox-group>
              </div>
            </div>
            <p v-if="fixedSideTextsDraft.length" class="muted small">
              {{ fixedSideTextsDraft.join('；') }} · 组对历史：
              {{ fixedDraftPairingText || 'A/B 均选组后显示' }}
            </p>
            <p
              v-if="fixedSelectionError"
              :class="fixedSelectionTouched ? 'fixed-selection-error' : 'muted small'"
            >
              {{ fixedSelectionError }}
            </p>
          </template>
        </section>

        <el-alert
          v-if="generateDisabledReason"
          class="notice"
          type="info"
          :closable="false"
          show-icon
          :title="generateDisabledReason"
        />
        <el-alert
          v-if="actionError"
          class="notice"
          type="error"
          :closable="false"
          show-icon
          :title="actionError"
        />

        <el-alert
          v-if="grouping?.rosterDiff.changed"
          class="notice"
          type="warning"
          :closable="false"
          show-icon
          title="本场确认名单已变化；当前分组不会自动重算，请按需重新生成。"
        >
          <p v-if="rosterDiffNames.added.length" class="small">
            新增：{{ rosterDiffNames.added.join('、') }}
          </p>
          <p v-if="rosterDiffNames.removed.length" class="small">
            移除：{{ rosterDiffNames.removed.join('、') }}
          </p>
        </el-alert>

        <div class="summary-grid">
          <div class="summary-card">
            <span>{{ groupingTeamName(selectedMatch, 'A') }}</span>
            <b>{{ teamTotal('A') }}</b>
            <small>{{ draftTeams.A.length }} 人</small>
          </div>
          <div class="summary-card">
            <span>{{ groupingTeamName(selectedMatch, 'B') }}</span>
            <b>{{ teamTotal('B') }}</b>
            <small>{{ draftTeams.B.length }} 人</small>
          </div>
          <div class="summary-card">
            <span>分差</span>
            <b>{{ teamDiff }}</b>
            <small>目标：尽量接近 0</small>
          </div>
        </div>

        <el-alert
          v-for="warning in grouping?.warnings ?? []"
          :key="warning"
          class="warning-line"
          type="warning"
          :closable="false"
          show-icon
          :title="warning"
        />

        <section v-if="fixedSideTexts.length" class="card fixed-result">
          <div class="fixed-group-panel__head">
            <h3>侧别固定组</h3>
            <span v-if="fixedPairingText" class="muted small">
              组对历史：{{ fixedPairingText }}
            </span>
          </div>
          <p v-for="text in fixedSideTexts" :key="text">{{ text }}</p>
          <div v-if="fixedFillTexts.length" class="fixed-fill-list">
            <span class="muted small">自动补位（机动池）：</span>
            <span v-for="fill in fixedFillTexts" :key="fill" class="fixed-fill">{{ fill }}</span>
          </div>
          <p v-else class="muted small">无自动补位（所选固定组成员均在场）。</p>
        </section>

        <div v-loading="loadingGrouping" class="page-body">
          <el-alert
            v-if="groupingError"
            type="error"
            :title="groupingError"
            :closable="false"
            show-icon
          >
            <el-button size="small" @click="retryGrouping">重试</el-button>
          </el-alert>

          <el-empty v-else-if="!hasGrouping" description="尚未生成分组" />

          <template v-else>
            <p v-if="selectedPlayer && canGenerate" class="hint">
              已选择球员；点击另一队的“移到 X 队”完成调整，桌面端也可直接拖拽。
            </p>
            <div class="group-admin-grid">
              <section
                v-for="team in groupingTeams"
                :key="team"
                class="group-admin-column"
                :class="{
                  'group-admin-column--drop':
                    canGenerate && selectedPlayer && selectedPlayer.team !== team,
                }"
                @dragover="onDragOver"
                @drop="onDrop($event, team)"
                @click="onColumnClick($event, team)"
              >
                <header class="group-admin-head">
                  <div class="group-title">
                    <h3>{{ team }} 队 · {{ groupingTeamName(selectedMatch, team) }}</h3>
                    <el-button
                      v-if="canGenerate"
                      size="small"
                      type="primary"
                      plain
                      :disabled="!draftTeams[team].length"
                      @click.stop="openCaptainDialog(team)"
                    >
                      分配队长
                    </el-button>
                  </div>
                  <div class="head-actions">
                    <span class="muted small">{{ teamTotal(team) }} 分</span>
                    <el-button
                      v-if="canGenerate && selectedPlayer && selectedPlayer.team !== team"
                      size="small"
                      type="primary"
                      plain
                      @click="movePlayer(selectedPlayer.playerId, team)"
                    >
                      移到 {{ team }} 队
                    </el-button>
                  </div>
                </header>
                <div v-for="bucket in positionBuckets" :key="bucket.key" class="position-block">
                  <p class="position-title">{{ bucket.label }}</p>
                  <div
                    v-for="player in playersByPosition(team, bucket.key)"
                    :key="player.playerId"
                    class="group-player"
                    :class="{
                      'group-player--draggable': canGenerate,
                      'group-player--selected': selectedPlayer?.playerId === player.playerId,
                      'group-player--captain': draftCaptains[team] === player.playerId,
                    }"
                    :draggable="canGenerate"
                    @dragstart="onDragStart($event, player, team)"
                    @click="toggleSelect(player.playerId, team)"
                  >
                    <strong>{{ playerLabel(player) }}</strong>
                    <span v-if="draftCaptains[team] === player.playerId" class="captain-tag">
                      队长
                    </span>
                    <SkillStars
                      v-if="player.finalScore != null"
                      :skill="player.finalScore"
                      :title="skillAriaLabel(player.finalScore)"
                    />
                    <span class="score">{{ (player.finalScore ?? 0).toFixed(2) }}</span>
                  </div>
                  <p v-if="!playersByPosition(team, bucket.key).length" class="empty-inline">—</p>
                </div>
              </section>
            </div>

            <section class="card position-card">
              <h3>位置分布</h3>
              <div class="position-grid">
                <div v-for="row in positionRows" :key="row.position">
                  <span>{{ row.label }}</span>
                  <b>{{ row.a }} : {{ row.b }}</b>
                </div>
              </div>
            </section>
          </template>
        </div>

        <section v-loading="loadingRoster" class="roster-section card">
          <header class="roster-head">
            <h3>本场确认报名</h3>
            <span class="muted small">{{ confirmedRoster.length }} 人</span>
          </header>
          <p v-if="rosterError" class="hint hint--warning">{{ rosterError }}</p>
          <div class="roster-grid">
            <template v-if="hasGrouping">
              <div v-for="team in groupingTeams" :key="team">
                <p class="position-title">
                  {{ team }} 队 · {{ groupingTeamName(selectedMatch, team) }}
                </p>
                <div v-for="row in rosterByTeam[team]" :key="row.player.id" class="roster-row">
                  <span>{{ playerLabel(row.player) }}</span>
                  <span class="roster-meta">
                    <SkillStars
                      :skill="row.player.skill"
                      :title="skillAriaLabel(row.player.skill)"
                    />
                    <span class="skill-value">{{ formatSkill(row.player.skill) }}</span>
                    <el-tag size="small" :type="row.type === 1 ? 'success' : 'info'" effect="light">
                      {{ row.type === 1 ? '正式球员' : '外挂' }}
                    </el-tag>
                  </span>
                </div>
                <p v-if="!rosterByTeam[team].length" class="empty-inline">该队暂无球员</p>
              </div>
            </template>
            <template v-else>
              <div>
                <p class="position-title">正式球员</p>
                <div v-for="row in formalRoster" :key="row.player.id" class="roster-row">
                  <span>{{ playerLabel(row.player) }}</span>
                  <span class="roster-meta">
                    <SkillStars
                      :skill="row.player.skill"
                      :title="skillAriaLabel(row.player.skill)"
                    />
                    <span class="skill-value">{{ formatSkill(row.player.skill) }}</span>
                    <el-tag size="small" :type="rosterBadge(row).type" effect="light">
                      {{ rosterBadge(row).label }}
                    </el-tag>
                  </span>
                </div>
                <p v-if="!formalRoster.length" class="empty-inline">暂无正式球员</p>
              </div>
              <div>
                <p class="position-title">外挂球员</p>
                <div v-for="row in guestRoster" :key="row.player.id" class="roster-row">
                  <span>{{ playerLabel(row.player) }}</span>
                  <span class="roster-meta">
                    <SkillStars
                      :skill="row.player.skill"
                      :title="skillAriaLabel(row.player.skill)"
                    />
                    <span class="skill-value">{{ formatSkill(row.player.skill) }}</span>
                    <el-tag size="small" :type="rosterBadge(row).type" effect="light">
                      {{ rosterBadge(row).label }}
                    </el-tag>
                  </span>
                </div>
                <p v-if="!guestRoster.length" class="empty-inline">暂无外挂球员</p>
              </div>
            </template>
          </div>
        </section>

        <section v-if="ungroupedPlayers.length" class="card">
          <h3>未分组</h3>
          <div class="chip-list">
            <span v-for="player in ungroupedPlayers" :key="player.id" class="chip">
              {{ playerLabel(player) }}
            </span>
          </div>
        </section>

        <section v-if="nonParticipating.length" class="card">
          <h3>不参与分组</h3>
          <p class="muted small">含比赛不含外挂、账号不可用或不在本队的确认报名。</p>
          <div class="chip-list">
            <span v-for="row in nonParticipating" :key="row.player.id" class="chip">
              {{ playerLabel(row.player) }}
            </span>
          </div>
        </section>
      </template>
    </div>

    <el-dialog
      v-model="captainDialogVisible"
      :title="captainDialogTeam ? `分配 ${captainDialogTeam} 队队长` : '分配队长'"
      width="min(420px, 92vw)"
    >
      <el-radio-group v-model="captainDialogPlayerId" class="captain-options">
        <el-radio :value="null">不设队长</el-radio>
        <el-radio
          v-for="player in captainDialogPlayers"
          :key="player.playerId"
          :value="player.playerId"
        >
          {{ playerLabel(player) }}
        </el-radio>
      </el-radio-group>
      <template #footer>
        <el-button @click="closeCaptainDialog">取消</el-button>
        <el-button type="primary" @click="confirmCaptainDialog">确定</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="rulesVisible"
      title="分组规则说明"
      width="min(820px, 92vw)"
      class="grouping-rules"
    >
      <p class="muted small rules-note">
        分数口径为球员星级快照，不使用出场率、进球、助攻或权重配置。星级均衡与位置均衡共用四阶段流程，差异在「有效位置」的取法与目标优先级；按固定小组沿已公示固定组选组并从机动池补位。策略随分组落库，调整保持当前策略，切换策略须重新生成。
      </p>
      <article
        v-for="rule in GROUPING_STRATEGY_RULES"
        :key="rule.code"
        class="rule-card"
        :class="{ 'is-active': selectedStrategy === rule.code }"
      >
        <header class="rule-head">
          <h4>{{ GROUPING_STRATEGY_TEXT[rule.code] }}</h4>
          <el-tag v-if="rule.code === DEFAULT_GROUPING_STRATEGY" size="small" effect="plain">
            默认
          </el-tag>
          <el-tag v-if="selectedStrategy === rule.code" size="small" type="success" effect="plain">
            当前选择
          </el-tag>
        </header>
        <p class="rule-summary">{{ rule.summary }}</p>
        <ul class="rule-points">
          <li v-for="point in rule.points" :key="point">{{ point }}</li>
        </ul>
        <ol class="rule-chain">
          <li v-for="(step, index) in rule.steps" :key="step.title">
            <span class="chain-index">{{ index + 1 }}</span>
            <div class="chain-body">
              <strong>{{ step.title }}</strong>
              <small>{{ step.detail }}</small>
            </div>
          </li>
        </ol>
      </article>
    </el-dialog>
  </section>
</template>

<style scoped>
.grouping-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.page-body {
  min-height: 120px;
}

.toolbar {
  justify-content: space-between;
  gap: 16px;
}

.toolbar h3,
.card h3 {
  margin: 0 0 8px;
  font-size: 15px;
}

.toolbar-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  justify-content: flex-end;
}

.notice,
.warning-line {
  margin-bottom: 4px;
}

.fixed-group-panel,
.fixed-result {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.fixed-group-panel__head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: baseline;
  justify-content: space-between;
}

.fixed-group-panel > p,
.fixed-result > p {
  margin: 0;
}

.fixed-side-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.fixed-side h4 {
  margin: 0 0 8px;
  font-size: 13px;
}

.fixed-group-option {
  display: flex;
  align-items: flex-start;
  width: 100%;
  height: auto;
  margin-right: 0;
}

.fixed-group-option :deep(.el-checkbox__label) {
  display: flex;
  flex-direction: column;
  gap: 2px;
  white-space: normal;
}

.fixed-selection-error {
  color: var(--el-color-danger);
  font-size: 12px;
}

.fixed-fill-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
  align-items: baseline;
}

.fixed-fill {
  color: var(--yh-muted);
  font-size: 12px;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.summary-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.summary-card span,
.summary-card small {
  color: var(--yh-muted);
  font-size: 11px;
}

.summary-card b {
  font-size: 26px;
  letter-spacing: -0.04em;
}

.group-admin-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.group-admin-column {
  min-height: 280px;
  padding: 16px;
  background: var(--yh-surface);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius);
  box-shadow: var(--yh-shadow-sm);
}

.group-admin-column--drop {
  cursor: pointer;
  border-color: var(--yh-green);
  box-shadow: inset 0 0 0 1px var(--yh-green);
}

.group-admin-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  padding-bottom: 10px;
  margin-bottom: 10px;
  border-bottom: 1px solid var(--yh-line);
}

.group-title {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  min-width: 0;
}

.group-admin-head h3 {
  margin: 0;
  font-size: 15px;
}

.head-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  justify-content: flex-end;
}

.position-block {
  margin-bottom: 10px;
}

.position-title {
  margin: 8px 0 6px;
  color: var(--yh-muted);
  font-size: 12px;
  font-weight: 600;
}

.group-player {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px;
  margin-bottom: 6px;
  font-size: 12px;
  background: var(--yh-surface-soft);
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius-sm);
}

.group-player--draggable {
  cursor: grab;
}

.group-player--selected {
  background: var(--yh-blue-soft);
  border-color: var(--yh-blue);
}

.group-player--captain {
  border-color: var(--el-color-warning-light-5);
}

.captain-tag {
  flex: none;
  padding: 1px 6px;
  color: var(--el-color-warning-dark-2);
  font-size: 11px;
  font-weight: 600;
  background: var(--el-color-warning-light-9);
  border: 1px solid var(--el-color-warning-light-5);
  border-radius: 999px;
}

.captain-options {
  display: flex;
  flex-direction: column;
  gap: 6px;
  align-items: flex-start;
}

.group-player strong {
  margin-right: auto;
}

.group-player .score {
  min-width: 44px;
  font-weight: 700;
  text-align: right;
}

.position-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(90px, 1fr));
  gap: 10px;
}

.position-grid div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px;
  background: var(--yh-surface-soft);
  border-radius: var(--yh-radius-sm);
}

.position-grid span {
  color: var(--yh-muted);
  font-size: 12px;
}

.roster-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}

.roster-head h3 {
  margin: 0;
}

.roster-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.roster-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 0;
  border-bottom: 1px solid var(--yh-line);
  font-size: 12px;
}

.roster-meta {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 8px;
  margin-left: auto;
  white-space: nowrap;
}

.skill-value {
  min-width: 32px;
  color: var(--yh-ink);
  font-variant-numeric: tabular-nums;
  font-weight: 600;
  text-align: right;
}

.chip-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.chip {
  padding: 6px 10px;
  font-size: 12px;
  background: var(--yh-surface-soft);
  border: 1px solid var(--yh-line);
  border-radius: 999px;
}

@media (max-width: 1000px) {
  .group-admin-grid,
  .roster-grid,
  .summary-grid {
    grid-template-columns: 1fr;
  }

  .position-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .toolbar {
    flex-direction: column;
    align-items: stretch;
  }
}

.rules-note {
  margin: 0 0 14px;
  line-height: 1.6;
}

.rule-card {
  padding: 14px 16px;
  border: 1px solid var(--yh-line);
  border-radius: var(--yh-radius);
}

.rule-card + .rule-card {
  margin-top: 12px;
}

.rule-card.is-active {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.rule-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.rule-head h4 {
  margin: 0;
  font-size: 14px;
}

.rule-summary {
  margin: 8px 0;
  font-size: 13px;
}

.rule-points {
  margin: 0 0 12px;
  padding-left: 18px;
  color: var(--yh-muted);
  font-size: 12px;
  line-height: 1.7;
}

.rule-chain {
  margin: 0;
  padding: 0;
  list-style: none;
}

.rule-chain li {
  position: relative;
  display: flex;
  gap: 10px;
  padding-bottom: 10px;
}

.rule-chain li:last-child {
  padding-bottom: 0;
}

.rule-chain li:not(:last-child)::before {
  position: absolute;
  top: 26px;
  bottom: 0;
  left: 11px;
  width: 1px;
  background: var(--yh-line);
  content: '';
}

.chain-index {
  display: inline-flex;
  flex: 0 0 23px;
  align-items: center;
  justify-content: center;
  width: 23px;
  height: 23px;
  color: var(--el-color-primary);
  font-size: 12px;
  font-weight: 600;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 50%;
}

.chain-body strong {
  display: block;
  font-size: 13px;
  line-height: 1.5;
}

.chain-body small {
  display: block;
  color: var(--yh-muted);
  font-size: 12px;
  line-height: 1.6;
}

@media (max-width: 760px) {
  .fixed-side-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .toolbar-actions {
    justify-content: flex-start;
  }
}
</style>
