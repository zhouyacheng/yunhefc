<script setup lang="ts">
import { describeError } from '@yunhefc/api-client';
import type { VoteSummary } from '@yunhefc/shared';
import { formatDateTime } from '@yunhefc/shared';
import { Button, Empty, Loading, Pagination, Tag } from 'vant';
import { onMounted, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';

import ContentAccessGate from '../components/ContentAccessGate.vue';
import { listVotes } from '../features/vote/api';
import {
  VOTE_PAGE_SIZE_OPTIONS,
  VOTE_SCOPE_OPTIONS,
  ballotStateText,
  voteBadgeText,
  voteBadgeTone,
  voteChoiceText,
  voteScopeFromQuery,
  type VoteScope,
} from '../features/vote/presentation';
import { useVoteAccess } from '../features/vote/useVoteAccess';

const route = useRoute();
const router = useRouter();
const { state: access, ensureLoaded } = useVoteAccess();

const scope = ref<VoteScope>(voteScopeFromQuery(route.query.scope));
const items = ref<VoteSummary[]>([]);
const page = ref(1);
const pageSize = ref<number>(VOTE_PAGE_SIZE_OPTIONS[0]);
const total = ref(0);
const loading = ref(false);
const error = ref('');
let requestSeq = 0;

/** 范围写回 URL（默认进行中省略），刷新与前进后退保持一致。 */
function syncQuery(): void {
  const query: Record<string, string> = {};
  if (scope.value !== 0) {
    query.scope = String(scope.value);
  }
  void router.replace({ path: '/votes', query });
}

/** 响应浏览器前进/后退：URL 变化后回填范围并重取数据。 */
function applyRouteState(): void {
  const next = voteScopeFromQuery(route.query.scope);
  if (next === scope.value) {
    return;
  }
  scope.value = next;
  page.value = 1;
  if (access.value === 'ok') {
    void load();
  }
}

watch(
  () => route.query.scope,
  () => applyRouteState(),
);

async function load(): Promise<void> {
  const seq = ++requestSeq;
  loading.value = true;
  error.value = '';
  try {
    const result = await listVotes({
      scope: scope.value,
      page: page.value,
      pageSize: pageSize.value,
    });
    if (seq !== requestSeq) {
      return;
    }
    items.value = result.items;
    total.value = result.total;
    page.value = result.page;
  } catch (caught) {
    if (seq !== requestSeq) {
      return;
    }
    items.value = [];
    total.value = 0;
    error.value = describeError(caught, '投票加载失败，请稍后重试');
  } finally {
    if (seq === requestSeq) {
      loading.value = false;
    }
  }
}

function selectScope(next: VoteScope): void {
  if (scope.value === next) {
    return;
  }
  scope.value = next;
  page.value = 1;
  syncQuery();
  void load();
}

function onPageChange(next: number): void {
  page.value = next;
  void load();
}

function onPageSizeChange(event: Event): void {
  pageSize.value = Number((event.target as HTMLSelectElement).value);
  page.value = 1;
  void load();
}

function openVote(vote: VoteSummary): void {
  void router.push(`/votes/${vote.id}`);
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
      <p class="eyebrow">VOTE</p>
      <h1>投票</h1>
      <p class="muted">队内征集与评选 · 实名投票 · 截止即终态</p>
    </header>

    <ContentAccessGate
      :state="access"
      noun="投票"
      scope-text="投票"
      test-id-prefix="vote-list"
      @retry="boot"
    />

    <template v-if="access === 'ok'">
      <nav class="segmented" role="group" aria-label="投票范围">
        <button
          v-for="option in VOTE_SCOPE_OPTIONS"
          :key="option.value"
          type="button"
          :class="{ 'segmented__item--active': scope === option.value }"
          :data-scope="option.value"
          @click="selectScope(option.value)"
        >
          {{ option.label }}
        </button>
      </nav>

      <div v-if="loading" class="state"><Loading size="24">加载中…</Loading></div>

      <div v-else-if="error" class="state">
        <p class="muted">{{ error }}</p>
        <Button size="small" type="primary" @click="load()">重试</Button>
      </div>

      <Empty v-else-if="!items.length" description="暂无投票" />

      <template v-else>
        <article
          v-for="vote in items"
          :key="vote.id"
          class="card vote-card"
          :data-vote-id="vote.id"
        >
          <div class="vote-card__head">
            <b>{{ vote.title }}</b>
            <Tag class="status-tag" :class="`status-tag--${voteBadgeTone(vote.status, vote.closed)}`">
              {{ voteBadgeText(vote.status, vote.closed) }}
            </Tag>
          </div>
          <p class="muted small vote-card__meta">
            截止 {{ formatDateTime(vote.deadlineAt) }} · {{ vote.optionCount }} 个选项 ·
            {{ voteChoiceText(vote.maxChoices) }}
          </p>
          <div class="vote-card__foot">
            <span class="muted small">
              已投 {{ vote.votedCount }} / 应投 {{ vote.eligibleCount }} · 我的投票：{{
                ballotStateText(vote.ballotState)
              }}
            </span>
            <Button size="small" type="primary" @click="openVote(vote)">
              {{ vote.status === 0 && !vote.closed ? '去投票' : '看结果' }}
            </Button>
          </div>
        </article>

        <footer class="page-footer">
          <label class="page-size">
            每页
            <select :value="pageSize" aria-label="投票每页条数" @change="onPageSizeChange">
              <option v-for="size in VOTE_PAGE_SIZE_OPTIONS" :key="size" :value="size">
                {{ size }}
              </option>
            </select>
            条
          </label>
          <Pagination
            :model-value="page"
            mode="simple"
            :total-items="total"
            :items-per-page="pageSize"
            @change="onPageChange"
          />
        </footer>
      </template>
    </template>
  </section>
</template>

<style scoped>
.vote-card {
  padding: 14px;
  margin-bottom: 12px;
}

.vote-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.vote-card__meta {
  margin: 6px 0;
}

.vote-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
</style>
