<script setup lang="ts">
import type { TeamDashboard } from '@yunhefc/shared';
import { DASHBOARD_CHART_LABELS } from '@yunhefc/shared';
import { Button, Empty, Loading } from 'vant';
import { computed, onMounted, ref } from 'vue';

import AccessGate from '../components/AccessGate.vue';
import EChart from '../components/EChart.vue';
import { getTeamDashboard } from '../features/dashboard/api';
import {
  goalsAssistsOption,
  ledgerOption,
  monthlyGoalsAssistsOption,
  positionPieOption,
  registrationsOption,
  regionBarOption,
} from '../features/dashboard/chart-options';
import {
  buildDashboardBoard,
  dashboardMoneyText,
  type DashboardBoardView,
} from '../features/dashboard/presentation';
import { useDashboardAccess } from '../features/dashboard/useDashboardAccess';

/** C19 球队看板只读聚合（02 §5.20、05 §3.22 DBD-01）。 */
const { state: access, ensureLoaded } = useDashboardAccess();

const dashboard = ref<TeamDashboard | null>(null);
const board = ref<DashboardBoardView | null>(null);
const loading = ref(false);
const error = ref('');

const positionOption = computed(() =>
  dashboard.value ? positionPieOption(dashboard.value) : null,
);
const goalsOption = computed(() => (dashboard.value ? goalsAssistsOption(dashboard.value) : null));
const monthlyGoalsOption = computed(() =>
  dashboard.value ? monthlyGoalsAssistsOption(dashboard.value) : null,
);
const registrationsChart = computed(() =>
  dashboard.value ? registrationsOption(dashboard.value) : null,
);
const regionOption = computed(() => (dashboard.value ? regionBarOption(dashboard.value) : null));
const ledgerChart = computed(() => (dashboard.value ? ledgerOption(dashboard.value) : null));

const totalFormal = computed(() =>
  (dashboard.value?.matchRegistrations ?? []).reduce((sum, row) => sum + row.formalCount, 0),
);
const totalGuest = computed(() =>
  (dashboard.value?.matchRegistrations ?? []).reduce((sum, row) => sum + row.guestCount, 0),
);

async function load(): Promise<void> {
  loading.value = true;
  error.value = '';
  try {
    const view = await getTeamDashboard();
    dashboard.value = view;
    board.value = buildDashboardBoard(view);
  } catch {
    error.value = '球队看板加载失败，请稍后重试';
  } finally {
    loading.value = false;
  }
}

async function boot(): Promise<void> {
  await ensureLoaded();
  if (access.value === 'ok') {
    await load();
  }
}

onMounted(boot);
</script>

<template>
  <section class="page">
    <header class="page-head">
      <p class="eyebrow">TEAM DASHBOARD</p>
      <h1>球队看板</h1>
      <p class="muted">运营数据一览</p>
    </header>

    <AccessGate
      :state="access"
      noun="球队看板"
      scope-text="球队看板"
      test-id-prefix="dashboard"
      @retry="boot"
    />

    <template v-if="access === 'ok'">
      <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

      <div v-else-if="error" class="state">
        <p class="muted">{{ error }}</p>
        <Button size="small" type="primary" @click="load">重试</Button>
      </div>

      <template v-else-if="board">
        <p class="muted small dashboard-window">近 12 个月统计窗口 {{ board.windowText }}</p>

        <div class="dashboard-grid">
          <section
            v-if="board.showMembers"
            class="card dashboard-card dashboard-card--wide"
            data-testid="dashboard-members"
          >
            <header class="dashboard-card__head">
              <h2>人员统计</h2>
            </header>
            <div class="dashboard-members">
              <div class="dashboard-members__item">
                <span class="dashboard-members__label">正式队员</span>
                <strong class="dashboard-members__value"
                  >{{ board.members.formalCount }}<small> 人</small></strong
                >
              </div>
              <div class="dashboard-members__item">
                <span class="dashboard-members__label">外挂</span>
                <strong class="dashboard-members__value"
                  >{{ board.members.guestCount }}<small> 人</small></strong
                >
              </div>
            </div>
          </section>

          <template v-if="board.anyChart">
            <section
              v-if="board.charts.positions"
              class="card dashboard-card"
              data-testid="dashboard-positions"
            >
              <header class="dashboard-card__head">
                <h2>{{ DASHBOARD_CHART_LABELS.positions }}</h2>
                <span class="muted small">共 {{ board.playerCount }} 名正式球员</span>
              </header>
              <Empty v-if="board.playerCount === 0" description="暂无在册正式球员" />
              <EChart
                v-else-if="positionOption"
                :option="positionOption"
                height="240px"
                aria-label="位置分布环图"
              />
            </section>

            <section
              v-if="board.charts.goals"
              class="card dashboard-card"
              data-testid="dashboard-goals"
            >
              <header class="dashboard-card__head">
                <h2>{{ DASHBOARD_CHART_LABELS.goals }}</h2>
                <span class="muted small"
                  >进球 {{ board.totalGoals }} · 助攻 {{ board.totalAssists }}</span
                >
              </header>
              <EChart
                v-if="goalsOption"
                :option="goalsOption"
                height="240px"
                aria-label="赛季进球与助攻柱状图"
              />
            </section>

            <section
              v-if="board.charts.monthlyGoals"
              class="card dashboard-card"
              data-testid="dashboard-monthly-goals"
            >
              <header class="dashboard-card__head">
                <h2>{{ DASHBOARD_CHART_LABELS.monthlyGoals }}</h2>
                <span class="muted small"
                  >近 12 个月 · 进球 {{ board.monthlyGoals }} · 助攻
                  {{ board.monthlyAssists }}</span
                >
              </header>
              <EChart
                v-if="monthlyGoalsOption"
                :option="monthlyGoalsOption"
                height="240px"
                aria-label="近 12 个月进球与助攻柱状图"
              />
            </section>

            <section
              v-if="board.charts.registrations"
              class="card dashboard-card"
              data-testid="dashboard-registrations"
            >
              <header class="dashboard-card__head">
                <h2>{{ DASHBOARD_CHART_LABELS.registrations }}</h2>
                <span class="muted small">
                  近 {{ board.matchCount }} 场 · 正式 {{ totalFormal }} / 外挂 {{ totalGuest }}
                </span>
              </header>
              <Empty v-if="board.matchCount === 0" description="暂无已结束比赛" />
              <EChart
                v-else-if="registrationsChart"
                :option="registrationsChart"
                height="260px"
                aria-label="每场报名人数堆叠柱状图"
              />
            </section>

            <section
              v-if="board.charts.regions"
              class="card dashboard-card"
              data-testid="dashboard-regions"
            >
              <header class="dashboard-card__head">
                <h2>{{ DASHBOARD_CHART_LABELS.regions }}</h2>
                <span class="muted small">覆盖 {{ board.regionCount }} 个地区</span>
              </header>
              <Empty v-if="board.regionCount === 0" description="暂无地区数据" />
              <EChart
                v-else-if="regionOption"
                :option="regionOption"
                :height="`${Math.max(180, board.regionCount * 32)}px`"
                aria-label="地区分布横向条形图"
              />
            </section>

            <section
              v-if="board.charts.ledger"
              class="card dashboard-card dashboard-card--wide"
              data-testid="dashboard-ledger"
            >
              <header class="dashboard-card__head">
                <h2>{{ DASHBOARD_CHART_LABELS.ledger }}</h2>
                <span class="muted small">
                  收入 {{ dashboardMoneyText(board.totalIncome) }} · 支出
                  {{ dashboardMoneyText(board.totalExpense) }}
                </span>
              </header>
              <EChart
                v-if="ledgerChart"
                :option="ledgerChart"
                height="240px"
                aria-label="每月收入与支出柱状图"
              />
            </section>
          </template>
        </div>

        <div v-if="!board.anyChart" class="state" data-testid="dashboard-empty">
          <Empty description="管理员暂未开放看板图表" />
        </div>
      </template>
    </template>
  </section>
</template>
