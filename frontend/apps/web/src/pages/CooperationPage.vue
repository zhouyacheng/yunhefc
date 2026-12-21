<script setup lang="ts">
import {
  buildCooperationBoard,
  COOPERATION_EMPTY_TEXT,
  COOPERATION_TOP_PAIR_EMPTY_TEXT,
  type CooperationBoard,
} from '@yunhefc/shared';
import { Button, Empty, Loading } from 'vant';
import { computed, onMounted, ref } from 'vue';

import CooperationMatrix from '../components/CooperationMatrix.vue';
import EChart from '../components/EChart.vue';
import { getCooperation } from '../features/cooperation/api';
import { cooperationTopPairsOption } from '../features/cooperation/chart-options';

/** C20 相互配合（助攻）统计：公开只读，全部已结束比赛（05 §3.24 COOP-01、02 §5.21）。 */
const board = ref<CooperationBoard | null>(null);
const loading = ref(true);
const error = ref('');

const chartOption = computed(() =>
  board.value && board.value.topRows.length > 0
    ? cooperationTopPairsOption(board.value.topRows)
    : null,
);
const chartHeight = computed(() =>
  board.value ? `${Math.max(220, board.value.topRows.length * 52 + 64)}px` : '220px',
);

async function load(): Promise<void> {
  loading.value = true;
  error.value = '';
  try {
    const view = await getCooperation();
    board.value = buildCooperationBoard(view);
  } catch {
    board.value = null;
    error.value = '相互配合加载失败，请稍后重试';
  } finally {
    loading.value = false;
  }
}

onMounted(load);
</script>

<template>
  <section class="page">
    <header class="page-head">
      <p class="eyebrow">COOPERATION</p>
      <h1>相互配合</h1>
      <p class="muted">全部已结束比赛 · 助攻配合矩阵与前 5 名球员</p>
    </header>

    <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

    <div v-else-if="error" class="state" data-testid="cooperation-error">
      <p class="muted">{{ error }}</p>
      <Button size="small" type="primary" @click="load">重试</Button>
    </div>

    <template v-else-if="board">
      <p v-if="board.guestHint" class="cooperation-hint" data-testid="cooperation-guest-hint">
        {{ board.guestHint }}
      </p>

      <div v-if="!board.hasData" class="state" data-testid="cooperation-empty">
        <Empty :description="COOPERATION_EMPTY_TEXT" />
      </div>

      <template v-else>
        <section class="card cooperation-section" data-testid="cooperation-matrix">
          <header class="cooperation-section__head">
            <div>
              <h2>相互配合矩阵</h2>
              <p class="muted small">行「从」= 助攻者 · 列「到」= 进球者</p>
            </div>
            <div class="cooperation-kpis">
              <span class="cooperation-kpi"><b>{{ board.players.length }}</b><span>名球员</span></span>
              <span class="cooperation-kpi"><b>{{ board.totalAssists }}</b><span>次助攻</span></span>
            </div>
          </header>
          <div class="cooperation-heat-legend" data-testid="cooperation-heat-legend">
            <span class="cooperation-heat-legend__title">配合次数</span>
            <span class="cooperation-heat-legend__item">
              <i class="cooperation-swatch cooperation-swatch--1"></i>1–2
            </span>
            <span class="cooperation-heat-legend__item">
              <i class="cooperation-swatch cooperation-swatch--2"></i>3–5
            </span>
            <span class="cooperation-heat-legend__item">
              <i class="cooperation-swatch cooperation-swatch--3"></i>6–9
            </span>
            <span class="cooperation-heat-legend__item">
              <i class="cooperation-swatch cooperation-swatch--4"></i>10+
            </span>
            <span class="cooperation-heat-legend__item">
              <i class="cooperation-swatch cooperation-swatch--self"></i>自身
            </span>
            <span class="cooperation-heat-legend__zero">空白 = 0</span>
          </div>
          <CooperationMatrix
            :row-chunks="board.rowChunks"
            :column-chunks="board.columnChunks"
            :total-assists="board.totalAssists"
          />
        </section>

        <section class="card cooperation-section" data-testid="cooperation-top">
          <header class="cooperation-section__head">
            <div>
              <h2>相互配合前 5 名球员</h2>
              <p class="muted small">双向助攻总数最高的 5 组搭档</p>
            </div>
          </header>
          <Empty v-if="board.topRows.length === 0" :description="COOPERATION_TOP_PAIR_EMPTY_TEXT" />
          <template v-else>
            <div class="cooperation-chart-panel">
              <EChart
                v-if="chartOption"
                :option="chartOption"
                :height="chartHeight"
                aria-label="相互配合前 5 名球员横向堆叠条形图"
              />
            </div>
            <div class="cooperation-detail">
              <div class="cooperation-detail__head">
                <span>组合明细</span>
                <span class="muted small">按双向助攻总数降序</span>
              </div>
              <div class="cooperation-top-table-wrap">
                <table class="cooperation-top-table" data-testid="cooperation-top-table">
                  <thead>
                    <tr>
                      <th scope="col">球员</th>
                      <th scope="col">总数</th>
                      <th scope="col"><i class="cooperation-dot cooperation-dot--forward"></i>→</th>
                      <th scope="col"><i class="cooperation-dot cooperation-dot--backward"></i>←</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="(row, index) in board.topRows" :key="row.pairLabel">
                      <th scope="row">
                        <span class="cooperation-rank" :class="{ 'cooperation-rank--top': index === 0 }">
                          {{ index + 1 }}
                        </span>
                        <span class="cooperation-pair">
                          <span class="cooperation-pair-person">{{ row.first.name }}</span>
                          <span class="cooperation-pair-arrow" aria-hidden="true">⇄</span>
                          <span class="cooperation-pair-person">{{ row.second.name }}</span>
                        </span>
                      </th>
                      <td class="cooperation-num cooperation-num--total">{{ row.total }}</td>
                      <td class="cooperation-num">{{ row.firstToSecond }}</td>
                      <td class="cooperation-num">{{ row.secondToFirst }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </template>
        </section>
      </template>
    </template>
  </section>
</template>
