<script setup lang="ts">
import { Button, Empty, Loading } from 'vant';
import { onMounted, ref } from 'vue';

import AccessGate from '../components/AccessGate.vue';
import { getCurrentFixedGroups } from '../features/fixedgroup/api';
import FixedMemberRow from '../features/fixedgroup/FixedMemberRow.vue';
import { loadFixedGroupBoard } from '../features/fixedgroup/load';
import type { FixedGroupBoardView } from '../features/fixedgroup/presentation';
import { useFixedGroupAccess } from '../features/fixedgroup/useFixedGroupAccess';

/** C17 季度固定小组只读公示（02 §5.18、05 §3.21 FGR-01）：无写操作与分享入口。 */
const { state: access, ensureLoaded } = useFixedGroupAccess();

const board = ref<FixedGroupBoardView | null>(null);
const loading = ref(false);
const error = ref('');

async function load(): Promise<void> {
  loading.value = true;
  const result = await loadFixedGroupBoard(getCurrentFixedGroups);
  board.value = result.board;
  error.value = result.error;
  loading.value = false;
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
      <p class="eyebrow">FIXED GROUPS</p>
      <h1>季度固定小组</h1>
      <p class="muted">每季度重新分组，公示后锁定</p>
    </header>

    <AccessGate
      :state="access"
      noun="固定小组"
      scope-text="季度固定小组"
      test-id-prefix="fixed-group"
      @retry="boot"
    />

    <template v-if="access === 'ok'">
      <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

      <div v-else-if="error" class="state">
        <p class="muted">{{ error }}</p>
        <Button size="small" type="primary" @click="load">重试</Button>
      </div>

      <Empty v-else-if="!board || !board.hasPublished" description="本季度分组尚未公示" />

      <template v-else>
        <section class="card fixed-quarter">
          <div class="fixed-quarter__head">
            <h2 class="fixed-quarter__title">{{ board.quarterText }}</h2>
            <span class="muted small">公示 {{ board.publishedText }}</span>
          </div>
          <p class="muted small">统计窗口 {{ board.windowText }} · 统计为公示时快照</p>
        </section>

        <div class="fixed-groups">
          <section
            v-for="group in board.groups"
            :key="group.id"
            class="card fixed-group"
            :data-group-no="group.groupNo"
          >
            <header class="fixed-group__head">
              <h3>{{ group.name }}</h3>
              <span class="fixed-group__coverage small">
                <span v-for="label in group.coverage.present" :key="label" class="coverage-chip">
                  {{ label }}
                </span>
                <span v-if="group.gapText" class="gap-badge">{{ group.gapText }}</span>
              </span>
            </header>
            <FixedMemberRow
              v-for="member in group.members"
              :key="member.playerId"
              :member="member"
            />
          </section>
        </div>

        <section class="card fixed-pool">
          <header class="fixed-group__head">
            <h3>机动池</h3>
            <span class="muted small">{{ board.poolCountText }}</span>
          </header>
          <p v-if="!board.pool.length" class="muted small">无机动池成员</p>
          <FixedMemberRow v-for="member in board.pool" :key="member.playerId" :member="member" />
        </section>

        <p class="muted small">
          门将不要求每组一名；比赛选两组时按两队合计校验。固定小组成员公示后仅支持跨组等额互换。
        </p>
      </template>
    </template>
  </section>
</template>

<style scoped>
.fixed-quarter__head {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 16px;
  align-items: baseline;
  justify-content: space-between;
}

.fixed-quarter__title {
  margin: 0;
  font-size: 1.2rem;
}

.fixed-groups {
  display: grid;
  gap: 16px;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
}

.fixed-group__head {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
  align-items: center;
  justify-content: space-between;
}

.fixed-group__head h3 {
  margin: 0;
}

.fixed-group__coverage {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.coverage-chip {
  padding: 1px 8px;
  color: var(--yh-green);
  background: rgba(22, 163, 74, 0.12);
  border-radius: 999px;
}

.gap-badge {
  padding: 1px 8px;
  color: #b45309;
  background: rgba(245, 158, 11, 0.16);
  border-radius: 999px;
}
</style>
